use crate::security::DomainPolicy;
use parking_lot::Mutex;
use serde::{Deserialize, Serialize};
use serde_json::{json, Map, Value};
use std::collections::HashMap;
use std::path::{Path, PathBuf};
use std::sync::Arc;
use std::time::Duration;
use url::Url;

#[derive(Debug, Clone, PartialEq)]
pub struct ToolRequest {
    pub method: String,
    pub url: String,
    pub headers: HashMap<String, String>,
    pub body: Option<Vec<u8>>,
    pub content_type: Option<String>,
    pub timeout_ms: u64,
}

pub fn prepare_request(recipe: &Value, values: &Map<String, Value>) -> Result<ToolRequest, (String, String)> {
    validate_inputs(recipe.get("inputs"), values)?;
    let raw = recipe
        .get("request")
        .ok_or_else(|| ("E_PARSE".into(), "Recipe 缺少 request".into()))?;
    let resolved = resolve(raw, values);
    let method = resolved
        .get("method")
        .and_then(|v| v.as_str())
        .unwrap_or("GET")
        .to_ascii_uppercase();
    if !matches!(
        method.as_str(),
        "GET" | "POST" | "PUT" | "PATCH" | "DELETE" | "HEAD"
    ) {
        return Err(("E_PARSE".into(), "请求方法不支持".into()));
    }
    let mut url = placeholders(resolved.get("url").and_then(|v| v.as_str()).unwrap_or(""), values);
    let mut parsed = Url::parse(&url).map_err(|_| ("E_PARSE".into(), "请求 URL 不合法".into()))?;
    if let Some(query) = resolved.get("query").and_then(|v| v.as_object()) {
        let mut pairs = parsed.query_pairs_mut();
        for (key, value) in query {
            pairs.append_pair(
                &key.chars().take(200).collect::<String>(),
                &value_to_string(value),
            );
        }
    }
    url = parsed.to_string();
    let mut headers = HashMap::new();
    if let Some(input) = resolved.get("headers").and_then(|v| v.as_object()) {
        for (key, value) in input.iter().take(50) {
            let text = value_to_string(value);
            if !key.trim().is_empty()
                && !key.eq_ignore_ascii_case("host")
                && !key.eq_ignore_ascii_case("cookie")
                && !text.contains(['\r', '\n'])
            {
                headers.insert(key.clone(), text.chars().take(4000).collect());
            }
        }
    }
    let mut body = None;
    let mut content_type = resolved
        .get("contentType")
        .and_then(|v| v.as_str())
        .filter(|v| !v.is_empty())
        .map(str::to_string);
    if let Some(spec) = resolved.get("body") {
        if let Some(value) = spec.get("$json") {
            body = Some(serde_json::to_vec(value).map_err(|e| ("E_INTERNAL".into(), e.to_string()))?);
            content_type.get_or_insert_with(|| "application/json; charset=utf-8".into());
        } else if let Some(value) = spec.get("$form").and_then(|v| v.as_object()) {
            body = Some(
                url::form_urlencoded::Serializer::new(String::new())
                    .extend_pairs(value.iter().map(|(k, v)| (k.as_str(), value_to_string(v))))
                    .finish()
                    .into_bytes(),
            );
            content_type.get_or_insert_with(|| "application/x-www-form-urlencoded".into());
        } else if let Some(value) = spec.get("$text") {
            body = Some(value_to_string(value).into_bytes());
            content_type.get_or_insert_with(|| "text/plain; charset=utf-8".into());
        } else if spec.is_string() {
            body = Some(value_to_string(spec).into_bytes());
        }
    }
    Ok(ToolRequest {
        method,
        url,
        headers,
        body,
        content_type,
        timeout_ms: resolved
            .get("timeoutMs")
            .and_then(|v| v.as_u64())
            .unwrap_or(30_000)
            .clamp(1_000, 120_000),
    })
}

pub async fn execute_recipe(
    recipe: &Value,
    values: &Map<String, Value>,
    policy: DomainPolicy,
) -> Result<Value, (String, String)> {
    let request = prepare_request(recipe, values)?;
    if !policy.allows_url(&request.url) {
        return Err(("E_PERMISSION".into(), "工具请求域名未获授权".into()));
    }
    let policy = Arc::new(policy);
    let redirect_policy = policy.clone();
    let mut builder = reqwest::Client::builder()
        .redirect(reqwest::redirect::Policy::custom(move |attempt| {
            if redirect_policy.allows_url(attempt.url().as_str()) {
                attempt.follow()
            } else {
                attempt.stop()
            }
        }))
        .timeout(Duration::from_millis(request.timeout_ms));
    if recipe
        .get("request")
        .and_then(|v| v.get("direct"))
        .and_then(|v| v.as_bool())
        == Some(true)
    {
        builder = builder.no_proxy();
    } else {
        builder = crate::net_proxy::apply_proxy_policy(builder);
    }
    let client = builder
        .build()
        .map_err(|e| ("E_INTERNAL".into(), e.to_string()))?;
    let mut call = client.request(
        reqwest::Method::from_bytes(request.method.as_bytes())
            .map_err(|e| ("E_PARSE".into(), e.to_string()))?,
        &request.url,
    );
    for (key, value) in &request.headers {
        call = call.header(key, value);
    }
    if let Some(content_type) = request.content_type {
        call = call.header("content-type", content_type);
    }
    if let Some(body) = request.body {
        call = call.body(body);
    }
    let response = call
        .send()
        .await
        .map_err(|e| ("E_NETWORK".into(), e.to_string()))?;
    let status = response.status().as_u16();
    let final_url = response.url().to_string();
    if !(200..300).contains(&status) {
        return Err(("E_HTTP".into(), format!("HTTP {status}")));
    }
    let bytes = response
        .bytes()
        .await
        .map_err(|e| ("E_NETWORK".into(), e.to_string()))?;
    if bytes.len() > 20 * 1024 * 1024 {
        return Err(("E_LIMIT".into(), "响应超过 20 MiB".into()));
    }
    let text = String::from_utf8_lossy(&bytes).to_string();
    extract_result(recipe, &text, &final_url)
}

pub fn extract_result(recipe: &Value, body: &str, final_url: &str) -> Result<Value, (String, String)> {
    let extract = recipe
        .get("extract")
        .cloned()
        .unwrap_or_else(|| json!({"type": "text"}));
    let value = extract_value(&extract, body, final_url)?;
    if value.is_null()
        && recipe
            .get("output")
            .and_then(|v| v.get("allowEmpty"))
            .and_then(|v| v.as_bool())
            != Some(true)
    {
        return Err(("E_PARSE".into(), "提取结果为空或字段不存在".into()));
    }
    let output = recipe.get("output").cloned().unwrap_or_else(|| json!({}));
    let output_type = output.get("type").and_then(|v| v.as_str()).unwrap_or("text");
    let values = if let Value::Array(rows) = &value {
        rows.iter().collect()
    } else {
        vec![&value]
    };
    let components: Vec<Value> = values
        .into_iter()
        .take(2000)
        .map(|item| {
            let text = match item {
                Value::Object(_) | Value::Array(_) => serde_json::to_string_pretty(item).unwrap_or_default(),
                Value::String(text) => text.clone(),
                other => value_to_string(other),
            };
            let mut props = json!({
                "title": output.get("title").and_then(|v| v.as_str()).unwrap_or(""),
                "copy": output.get("copy").and_then(|v| v.as_bool()).unwrap_or(true),
                "share": output.get("share").and_then(|v| v.as_bool()).unwrap_or(true)
            });
            let kind = if matches!(output_type, "cards" | "list") {
                "card"
            } else {
                output_type
            };
            if matches!(kind, "image" | "audio" | "video" | "file") {
                props["url"] = json!(text);
            } else {
                props["text"] = json!(text);
            }
            json!({"type": kind, "props": props})
        })
        .collect();
    Ok(json!({"components": components, "raw": value, "hasMore": false}))
}

fn extract_value(rule: &Value, body: &str, final_url: &str) -> Result<Value, (String, String)> {
    match rule.get("type").and_then(|v| v.as_str()).unwrap_or("text") {
        "text" => Ok(json!(body)),
        "json" | "jsonpath" => {
            let root: Value =
                serde_json::from_str(body).map_err(|e| ("E_PARSE".into(), format!("JSON 解析失败：{e}")))?;
            json_path(root, rule.get("rule").and_then(|v| v.as_str()).unwrap_or("$"))
        }
        "css" => {
            let document = scraper::Html::parse_document(body);
            let selector = scraper::Selector::parse(rule.get("rule").and_then(|v| v.as_str()).unwrap_or(""))
                .map_err(|_| ("E_PARSE".into(), "CSS 选择器无效".into()))?;
            let attr = rule.get("attr").and_then(|v| v.as_str()).unwrap_or("text");
            let mut rows = Vec::new();
            for element in document.select(&selector) {
                let value = match attr {
                    "text" => element.text().collect::<Vec<_>>().join("").trim().to_string(),
                    "html" => element.inner_html(),
                    other => {
                        let raw = element.attr(other.trim_start_matches("abs:")).unwrap_or("");
                        if other.starts_with("abs:") {
                            Url::parse(final_url)
                                .ok()
                                .and_then(|b| b.join(raw).ok())
                                .map(|u| u.to_string())
                                .unwrap_or_default()
                        } else {
                            raw.to_string()
                        }
                    }
                };
                rows.push(json!(value));
                if !rule.get("each").and_then(|v| v.as_bool()).unwrap_or(false) {
                    break;
                }
            }
            if rule.get("each").and_then(|v| v.as_bool()).unwrap_or(false) {
                Ok(Value::Array(rows))
            } else {
                Ok(rows.into_iter().next().unwrap_or(Value::Null))
            }
        }
        "regex" => {
            let regex = regex::Regex::new(rule.get("rule").and_then(|v| v.as_str()).unwrap_or(""))
                .map_err(|e| ("E_PARSE".into(), e.to_string()))?;
            let group = rule.get("group").and_then(|v| v.as_u64()).unwrap_or(0) as usize;
            Ok(regex
                .captures(body)
                .and_then(|c| c.get(group).map(|m| json!(m.as_str())))
                .unwrap_or(Value::Null))
        }
        _ => Err(("E_UNSUPPORTED".into(), "当前提取器暂不支持".into())),
    }
}

fn json_path(root: Value, path: &str) -> Result<Value, (String, String)> {
    if path.trim() == "$" {
        return Ok(root);
    }
    if !path.starts_with("$.") {
        return Err(("E_PARSE".into(), "JSONPath 必须以 $ 开头".into()));
    }
    let mut current = root;
    for part in path.trim_start_matches("$.").split('.') {
        let mut segments = part.split('[');
        let key = segments.next().unwrap_or("");
        if !key.is_empty() {
            current = current.get(key).cloned().unwrap_or(Value::Null);
        }
        for index in segments {
            let raw = index.trim_end_matches(']');
            if raw == "*" {
                current = Value::Array(current.as_array().cloned().unwrap_or_default());
            } else if let Ok(index) = raw.parse::<usize>() {
                current = current.get(index).cloned().unwrap_or(Value::Null);
            } else {
                return Err(("E_PARSE".into(), "JSONPath 下标无效".into()));
            }
        }
    }
    Ok(current)
}

fn resolve(value: &Value, values: &Map<String, Value>) -> Value {
    match value {
        Value::Object(map) if map.len() == 1 && map.contains_key("$value") => values
            .get(map.get("$value").and_then(|v| v.as_str()).unwrap_or(""))
            .cloned()
            .unwrap_or(Value::Null),
        Value::Object(map) => {
            Value::Object(map.iter().map(|(k, v)| (k.clone(), resolve(v, values))).collect())
        }
        Value::Array(rows) => Value::Array(rows.iter().map(|v| resolve(v, values)).collect()),
        other => other.clone(),
    }
}

fn placeholders(raw: &str, values: &Map<String, Value>) -> String {
    let mut out = raw.trim().to_string();
    if let Ok(regex) = regex::Regex::new(r"\{([A-Za-z0-9_.-]+)\}") {
        for captures in regex.captures_iter(raw) {
            let key = captures.get(1).map(|m| m.as_str()).unwrap_or("");
            let value = values.get(key).map(value_to_string).unwrap_or_default();
            let encoded = url::form_urlencoded::byte_serialize(value.as_bytes())
                .collect::<String>()
                .replace('+', "%20");
            out = out.replace(&captures[0], &encoded);
        }
    }
    out
}

fn value_to_string(value: &Value) -> String {
    match value {
        Value::String(text) => text.clone(),
        Value::Null => String::new(),
        other => other.to_string(),
    }
}

fn validate_inputs(inputs: Option<&Value>, values: &Map<String, Value>) -> Result<(), (String, String)> {
    let Some(rows) = inputs.and_then(|v| v.as_array()) else {
        return Ok(());
    };
    for input in rows.iter().take(200) {
        if input.get("required").and_then(|v| v.as_bool()) == Some(true) {
            let id = input.get("id").and_then(|v| v.as_str()).unwrap_or("");
            if values
                .get(id)
                .map(value_to_string)
                .unwrap_or_default()
                .trim()
                .is_empty()
            {
                return Err((
                    "E_INPUT".into(),
                    format!(
                        "请填写 {}",
                        input.get("label").and_then(|v| v.as_str()).unwrap_or(id)
                    ),
                ));
            }
        }
    }
    Ok(())
}

#[derive(Debug, Clone, Default, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct ToolHistoryEntry {
    pub key: String,
    pub summary: String,
    pub created_at_ms: i64,
}

#[derive(Default, Serialize, Deserialize)]
struct ToolState {
    favorites: Vec<String>,
    recent: Vec<String>,
    history: Vec<ToolHistoryEntry>,
}

pub struct ToolStore {
    path: PathBuf,
    state: Mutex<ToolState>,
}

impl ToolStore {
    pub fn open(data_dir: &Path) -> Result<Self, String> {
        let path = data_dir.join("tools.json");
        if let Some(parent) = path.parent() {
            std::fs::create_dir_all(parent).map_err(|e| e.to_string())?;
        }
        let state = std::fs::read(&path)
            .ok()
            .and_then(|bytes| serde_json::from_slice(&bytes).ok())
            .unwrap_or_default();
        Ok(Self {
            path,
            state: Mutex::new(state),
        })
    }

    pub fn snapshot(&self) -> Value {
        let state = self.state.lock();
        json!({"favorites": state.favorites, "recent": state.recent, "history": state.history})
    }

    pub fn favorite(&self, key: &str, enabled: bool) -> Result<Value, String> {
        let mut state = self.state.lock();
        state.favorites.retain(|x| x != key);
        if enabled && !key.is_empty() {
            state.favorites.push(key.to_string());
        }
        state.favorites.sort();
        self.persist(&state)?;
        drop(state);
        Ok(self.snapshot())
    }

    pub fn record_open(&self, key: &str) -> Result<Value, String> {
        let mut state = self.state.lock();
        state.recent.retain(|x| x != key);
        if !key.is_empty() {
            state.recent.insert(0, key.to_string());
        }
        state.recent.truncate(100);
        self.persist(&state)?;
        drop(state);
        Ok(self.snapshot())
    }

    pub fn record_result(&self, key: &str, summary: &str) -> Result<Value, String> {
        let mut state = self.state.lock();
        state.history.insert(
            0,
            ToolHistoryEntry {
                key: key.to_string(),
                summary: summary.chars().take(2000).collect(),
                created_at_ms: chrono::Utc::now().timestamp_millis(),
            },
        );
        state.history.sort_by_key(|row| -row.created_at_ms);
        state.history.truncate(1000);
        self.persist(&state)?;
        drop(state);
        Ok(self.snapshot())
    }

    pub fn clear(&self, history: bool, recent: bool) -> Result<Value, String> {
        let mut state = self.state.lock();
        if history {
            state.history.clear();
        }
        if recent {
            state.recent.clear();
        }
        self.persist(&state)?;
        drop(state);
        Ok(self.snapshot())
    }

    fn persist(&self, state: &ToolState) -> Result<(), String> {
        let bytes = serde_json::to_vec_pretty(state).map_err(|e| e.to_string())?;
        let tmp = self.path.with_extension("json.tmp");
        std::fs::write(&tmp, bytes).map_err(|e| e.to_string())?;
        if self.path.exists() {
            std::fs::remove_file(&self.path).map_err(|e| e.to_string())?;
        }
        std::fs::rename(tmp, &self.path).map_err(|e| e.to_string())
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn prepares_encoded_request_and_extracts_full_json() {
        let recipe = json!({
            "inputs": [{"id": "value", "required": true, "label": "查询内容"}],
            "request": {"url": "https://privacy.aiuys.com/api/query?value={value}", "headers": {"Accept": "application/json"}},
            "extract": {"type": "jsonpath", "rule": "$"},
            "output": {"type": "json"}
        });
        let values = Map::from_iter([("value".into(), json!("8.8.8.8 test"))]);
        let request = prepare_request(&recipe, &values).unwrap();
        assert_eq!(
            request.url,
            "https://privacy.aiuys.com/api/query?value=8.8.8.8%20test"
        );
        let result = extract_result(&recipe, r#"{"code":0,"data":{"names":[]}}"#, &request.url).unwrap();
        assert_eq!(result["raw"]["code"], 0);
        assert_eq!(result["components"][0]["type"], "json");
        assert!(result["components"][0]["props"]["text"]
            .as_str()
            .unwrap()
            .contains("names"));
        assert_eq!(prepare_request(&recipe, &Map::new()).unwrap_err().0, "E_INPUT");
    }

    #[test]
    fn supports_css_and_regex() {
        let css = json!({"extract": {"type": "css", "rule": "a", "attr": "abs:href", "each": true}, "output": {"type": "cards"}});
        let result = extract_result(&css, r#"<a href="/a">甲</a>"#, "https://example.com/root").unwrap();
        assert_eq!(result["raw"][0], "https://example.com/a");
        let regex = json!({"extract": {"type": "regex", "rule": "结果=(\\w+)", "group": 1}, "output": {}});
        assert_eq!(
            extract_result(&regex, "结果=done", "https://example.com").unwrap()["raw"],
            "done"
        );
    }

    #[test]
    fn store_clears_history_without_removing_favorites() {
        let dir = std::env::temp_dir().join(format!("idj-tool-{}", uuid::Uuid::new_v4()));
        let store = ToolStore::open(&dir).unwrap();
        store.favorite("p:t", true).unwrap();
        store.record_open("p:t").unwrap();
        store.record_result("p:t", "完成").unwrap();
        store.clear(true, false).unwrap();
        let snapshot = store.snapshot();
        assert_eq!(snapshot["favorites"].as_array().unwrap().len(), 1);
        assert_eq!(snapshot["recent"].as_array().unwrap().len(), 1);
        assert_eq!(snapshot["history"].as_array().unwrap().len(), 0);
        let _ = std::fs::remove_dir_all(dir);
    }
}
