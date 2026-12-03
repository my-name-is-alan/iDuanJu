//! 同步 v2 在 WebDAV 上的相对路径布局（规格「路径与兼容」）。

use crate::models::WebDavConfig;

/// v1 归档文件名，只读兼容，v2 绝不修改或删除。
pub const V1_FILE: &str = "sync.idjbackup";
pub const ROOT_DIR: &str = "sync2";
pub const MANIFEST_FILE: &str = "manifest.json";
pub const PREVIOUS_FILE: &str = "manifest.previous.json";
pub const BLOBS_DIR: &str = "blobs";

/// 相对 WebDAV 根目录的路径；用户配置的是 v1 文件名时，v2 目录取它的父目录。
pub struct V2Paths {
    pub v1: String,
    pub manifest: String,
    pub previous: String,
    root: String,
    blobs: String,
}

impl V2Paths {
    pub fn new(cfg: &WebDavConfig) -> Self {
        let (dir, v1) = split_remote(&cfg.remote_path);
        let root = join(&dir, ROOT_DIR);
        let blobs = join(&root, BLOBS_DIR);
        Self { v1, manifest: join(&root, MANIFEST_FILE), previous: join(&root, PREVIOUS_FILE), root, blobs }
    }

    pub fn blob(&self, sha256: &str) -> String {
        join(&self.blobs, sha256)
    }

    pub fn root(&self) -> &str {
        &self.root
    }

    pub fn blobs_dir(&self) -> &str {
        &self.blobs
    }
}

fn split_remote(remote_path: &str) -> (String, String) {
    let trimmed = remote_path.trim().trim_matches('/');
    if trimmed.is_empty() {
        return (String::new(), V1_FILE.to_string());
    }
    match trimmed.rsplit_once('/') {
        Some((dir, file)) if file.ends_with(".idjbackup") => (dir.to_string(), trimmed.to_string()),
        _ => (trimmed.to_string(), join(trimmed, V1_FILE)),
    }
}

fn join(prefix: &str, name: &str) -> String {
    if prefix.is_empty() {
        name.to_string()
    } else if name.is_empty() {
        prefix.to_string()
    } else {
        format!("{prefix}/{name}")
    }
}
