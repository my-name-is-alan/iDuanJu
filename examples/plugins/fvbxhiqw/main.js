/**
 * 911爆料 · iDuanJu idj1 video plugin
 *
 * Site sections:
 * - 首页: /
 * - 今日大瓜: /category/jrgb/
 *
 * The article DOM mixes text, encrypted images and one or more DPlayer instances in a single
 * `.post-content` tree. `detail()` converts that tree into an ordered `blocks` array. The host
 * renders each block in-place, shows video cards as posters, and launches its normal player only
 * after the user taps a card.
 *
 * Maintenance map:
 * - listUrl()/searchUrl(): page paths and pagination
 * - parseItems(): article cards; ads use `article.post-list-ad` and are deliberately ignored
 * - parseArticle(): title, cover, body blocks and video episodes
 * - parseVideo(): `.dplayer[data-config]` JSON, including fallback lines in `video.urls`
 * - IMAGE_TRANSFORM: AES-128-CBC parameters used by the site's image loader
 */

const SITE = 'https://bet.fvbxhiqw.cc';
const USER_AGENT =
  'Mozilla/5.0 (iPhone; CPU iPhone OS 18_5 like Mac OS X) ' +
  'AppleWebKit/605.1.15 (KHTML, like Gecko) Version/18.5 Mobile/15E148 Safari/604.1';

// Mirrors /usr/plugins/tbxw/js/zzz.js on the site. The plugin never decrypts in JavaScript:
// it supplies the transform and the App performs the bounded native image decode.
const IMAGE_TRANSFORM = {
  type: 'aes',
  key: 'f5d965df75336270',
  iv: '97b60394abc2fbe1',
  keyEncoding: 'utf8',
  ivEncoding: 'utf8',
  mode: 'cbc',
  padding: 'pkcs7'
};

const ENCRYPTED_IMAGE_PATH = /\/(?:xiao|upload|upload_01|uploads|hc237|upload-images)\//i;
const PROMO_TEXT = /(?:最新吃瓜地址|永久回家地址|永久网站地址|回家邮箱|911爆料官方app)/i;

function cleanText(value) {
  return String(value == null ? '' : value)
    .replace(/\u00a0/g, ' ')
    .replace(/[ \t\r\n]+/g, ' ')
    .trim();
}

function pageNumber(value) {
  const n = Number(value);
  return Number.isFinite(n) && n > 0 ? Math.floor(n) : 1;
}

function absoluteUrl(value, base) {
  let url = cleanText(value)
    .replace(/&amp;/g, '&')
    .replace(/\\\//g, '/');
  if (!url || /^(?:data|javascript|about):/i.test(url)) return '';
  if (url.indexOf('//') === 0) url = 'https:' + url;
  return host.url.resolve(base || SITE + '/', url);
}

function requestHeaders(referer) {
  return {
    'User-Agent': USER_AGENT,
    'Referer': referer || SITE + '/',
    'Accept': 'text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8',
    'Accept-Language': 'zh-CN,zh;q=0.9,en;q=0.6'
  };
}

function mediaHeaders(pageUrl) {
  return {
    'User-Agent': USER_AGENT,
    'Referer': pageUrl || SITE + '/',
    'Accept': '*/*',
    'Accept-Language': 'zh-CN,zh;q=0.9,en;q=0.6'
  };
}

async function requestPage(url, referer) {
  const target = absoluteUrl(url, referer || SITE + '/');
  if (!target) throw host.error('E_PARSE', '页面地址为空');
  const res = await host.http.request({
    url: target,
    headers: requestHeaders(referer),
    timeout: 20000
  });
  if (res.status === 404) throw host.error('E_NOT_FOUND', '页面不存在：' + target);
  if (res.status < 200 || res.status >= 300) {
    throw host.error('E_HTTP', 'HTTP ' + res.status + '：' + target);
  }
  const body = String(res.body == null ? '' : res.body);
  if (!body.trim()) throw host.error('E_PARSE', '页面正文为空：' + target);
  return {
    body: body,
    url: res.url || target,
    doc: host.html.parse(body, res.url || target)
  };
}

function listUrl(category, page) {
  const id = cleanText(category) || 'home';
  const p = pageNumber(page);
  if (id === 'home') return SITE + '/' + (p > 1 ? 'page/' + p + '/' : '');
  return SITE + '/category/' + encodeURIComponent(id) + '/' + (p > 1 ? p + '/' : '');
}

function searchUrl(keyword, page) {
  const q = cleanText(keyword);
  const p = pageNumber(page);
  return SITE + '/search/' + encodeURIComponent(q) + '/' + (p > 1 ? p + '/' : '');
}

function hasMore(doc) {
  return !!(doc.selectFirst('li.next a') || doc.selectFirst('link[rel="next"]'));
}

function imageUrl(node, base) {
  const raw = node.attr('data-xkrkllgl')
    || node.attr('data-original')
    || node.attr('data-src')
    || node.attr('src');
  return absoluteUrl(raw, base);
}

function imageNeedsDecrypt(url) {
  // QuickJS intentionally has no browser `URL` global. The host supplies host.url.resolve,
  // which is enough for relative links; this small parser is only for hostname/path tests.
  const m = String(url || '').match(/^https?:\/\/([^/?#]+)([^?#]*)/i);
  if (!m || !/(^|\.)vojggi\.cn$/i.test(m[1])) return false;
  return ENCRYPTED_IMAGE_PATH.test(m[2] || '');
}

function imageCaption(node) {
  const alt = cleanText(node.attr('alt'));
  const title = cleanText(node.attr('title'));
  const generic = /^(?:封面副本|图片|正文图片|zw|\d+\s+\d+W\d+px|img[-_ ]?\d+)$/i;
  if (alt && !generic.test(alt)) return alt;
  if (title && !generic.test(title)) return title;
  return '';
}

/**
 * The card thumbnail is not an <img>; the theme writes it into an inline
 * loadBannerDirect('...') call. Parse that first and only then use generic image fallbacks.
 */
function cardCover(card, base) {
  const script = card.selectFirst('script');
  if (script) {
    const m = String(script.html() || '').match(/loadBannerDirect\(\s*['"]([^'"]+)/i);
    if (m) return absoluteUrl(m[1], base);
  }
  const img = card.selectFirst('img[data-xkrkllgl], img[data-original], img[data-src], img');
  return img ? imageUrl(img, base) : '';
}

function parseItems(doc, pageUrl) {
  const items = [];
  const seen = {};
  const cards = doc.select('article[itemtype*="BlogPosting"]');
  for (const card of cards) {
    const cls = String(card.attr('class') || '').toLowerCase();
    if (cls.indexOf('post-list-ad') >= 0) continue;

    const linkNode = card.selectFirst('a[href*="/archives/"]');
    if (!linkNode) continue;
    const id = absoluteUrl(linkNode.attr('href'), pageUrl || SITE + '/');
    const title = cleanText(card.selectFirst('h2.post-card-title')?.text())
      .replace(/\s*热搜\s*HOT\s*$/i, '')
      || cleanText(card.selectFirst('[itemprop="headline"]')?.text());
    if (!id || !title || seen[id]) continue;
    seen[id] = true;

    const item = { id: id, title: title };
    const cover = cardCover(card, pageUrl || SITE + '/');
    if (cover) {
      item.cover = cover;
      item.coverHeaders = mediaHeaders(pageUrl || SITE + '/');
      if (imageNeedsDecrypt(cover)) item.coverTransform = IMAGE_TRANSFORM;
    }

    const published = card.selectFirst('[itemprop="datePublished"]');
    const date = cleanText(published?.attr('content') || published?.text()).slice(0, 10);
    if (date) item.remarks = date;

    const info = cleanText(card.selectFirst('.post-card-info')?.text());
    const categories = info
      .split(/[•,，]/)
      .map(cleanText)
      .filter(function (s) { return s && s.indexOf('20') !== 0; })
      .slice(0, 4);
    if (categories.length) item.tags = categories;
    items.push(item);
  }
  return items;
}

async function loadList(url, referer) {
  const page = await requestPage(url, referer);
  return {
    page: page,
    items: parseItems(page.doc, page.url),
    hasMore: hasMore(page.doc)
  };
}

function parseJsonAttribute(node, name) {
  const raw = node.attr(name);
  if (!raw) return null;
  try {
    return JSON.parse(raw);
  } catch (_) {
    return null;
  }
}

function uniqueVideoUrls(config, pageUrl) {
  const urls = [];
  const seen = {};
  const video = config && config.video ? config.video : {};
  const add = function (raw) {
    const url = absoluteUrl(raw, pageUrl);
    if (!url || seen[url]) return;
    seen[url] = true;
    urls.push(url);
  };
  add(video.url);
  if (Array.isArray(video.urls)) {
    for (const row of video.urls) add(row && row.url);
  }
  return urls;
}

function parseVideo(node, pageUrl, index) {
  const config = parseJsonAttribute(node, 'data-config');
  if (!config) return null;
  const urls = uniqueVideoUrls(config, pageUrl);
  if (!urls.length) return null;
  const video = config.video || {};
  const title = cleanText(node.attr('data-video_title'))
    || cleanText(video.title)
    || '正文视频 ' + (index + 1);
  const poster = absoluteUrl(video.pic, pageUrl);
  return {
    index: index,
    config: config,
    urls: urls,
    title: title,
    poster: poster
  };
}

function parseBody(doc, pageUrl) {
  const root = doc.selectFirst('.post-content[itemprop="articleBody"]')
    || doc.selectFirst('.post-content');
  if (!root) throw host.error('E_PARSE', '详情页没有正文区域');

  // Collect actual heading strings first. The host DOM wrapper intentionally exposes a small,
  // security-focused API without tagName, so matching text lets us preserve heading styling
  // while still iterating one ordered selector.
  const headingTexts = {};
  for (const h of root.select('h1, h2, h3, h4')) {
    const text = cleanText(h.text());
    if (text) headingTexts[text] = true;
  }

  const nodes = root.select('h1, h2, h3, h4, p, blockquote, .dplayer');
  const blocks = [];
  const videos = [];
  const seenImages = {};
  const seenVideos = {};

  for (const node of nodes) {
    const cls = String(node.attr('class') || '').toLowerCase();
    const isPlayer = cls.split(/\s+/).indexOf('dplayer') >= 0;
    if (isPlayer) {
      const configRaw = node.attr('data-config');
      if (!configRaw || seenVideos[configRaw]) continue;
      const video = parseVideo(node, pageUrl, videos.length);
      if (!video) continue;
      seenVideos[configRaw] = true;
      videos.push(video);
      blocks.push({
        type: 'video',
        url: video.urls[0],
        format: 'hls',
        poster: video.poster,
        posterHeaders: mediaHeaders(pageUrl),
        posterTransform: video.poster && imageNeedsDecrypt(video.poster) ? IMAGE_TRANSFORM : undefined,
        headers: mediaHeaders(pageUrl),
        caption: video.title
      });
      continue;
    }

    // DPlayer markup on this theme can be wrapped in a <p>. Its textContent contains all
    // controls and ad labels, so skip that paragraph and let the nested .dplayer block above
    // describe the video.
    const nestedPlayer = node.selectFirst('.dplayer');
    const text = cleanText(node.text());
    if (text && !nestedPlayer) {
      if (text.indexOf('关键词：') === 0 || text === '热门爆料') break;
      if (!PROMO_TEXT.test(text)) {
        blocks.push({
          type: 'text',
          text: text,
          style: headingTexts[text] ? 'heading' : undefined
        });
      }
    }

    const images = node.select('img[data-xkrkllgl], img[data-original], img[data-src]');
    for (const image of images) {
      const url = imageUrl(image, pageUrl);
      if (!url || seenImages[url]) continue;
      seenImages[url] = true;
      blocks.push({
        type: 'image',
        url: url,
        caption: imageCaption(image),
        headers: mediaHeaders(pageUrl),
        transform: imageNeedsDecrypt(url) ? IMAGE_TRANSFORM : undefined
      });
    }
  }

  return { blocks: blocks, videos: videos };
}

function parseDetail(doc, pageUrl) {
  const title = cleanText(doc.selectFirst('h1.post-title')?.text())
    || cleanText(doc.selectFirst('meta[property="og:title"]')?.attr('content'));
  if (!title) throw host.error('E_PARSE', '详情页没有标题');

  const body = parseBody(doc, pageUrl);
  if (!body.blocks.length) throw host.error('E_PARSE', '正文没有可展示内容');

  const firstImage = body.blocks.find(function (b) {
    return b.type === 'image' && b.url;
  });
  const desc = cleanText(doc.selectFirst('meta[property="og:description"]')?.attr('content'))
    || cleanText(body.blocks.find(function (b) { return b.type === 'text'; })?.text)
    || '';

  const episodes = body.videos.map(function (v, i) {
    return {
      id: 'video:' + i,
      name: body.videos.length > 1 ? '视频 ' + (i + 1) : '正文视频'
    };
  });

  const item = {
    title: title,
    desc: desc,
    episodes: episodes,
    totalEps: episodes.length,
    episodeLabel: episodes.length > 1 ? '共 ' + episodes.length + ' 段视频' : '长视频',
    lines: episodes.length ? [{ name: '正文视频', episodes: episodes }] : [],
    blocks: body.blocks
  };
  if (firstImage) {
    item.cover = firstImage.url;
    item.coverHeaders = firstImage.headers;
    if (firstImage.transform) item.coverTransform = firstImage.transform;
  }
  const keywords = cleanText(doc.selectFirst('meta[name="keywords"]')?.attr('content'));
  if (keywords) item.tags = keywords.split(',').map(cleanText).filter(Boolean).slice(0, 12);
  return item;
}

function detailUrl(value) {
  const raw = cleanText(value);
  if (!raw) throw host.error('E_PARSE', '详情 ID 为空');
  return absoluteUrl(raw, SITE + '/');
}

export default {
  async home() {
    const loaded = await loadList(listUrl('home', 1), SITE + '/');
    const categories = [
      { id: 'home', name: '首页', group: '首页', isHome: true },
      { id: 'jrgb', name: '今日大瓜', group: '今日大瓜' }
    ];
    if (!loaded.items.length) throw host.error('E_PARSE', '首页没有可用内容');
    return { categories: categories, items: loaded.items };
  },

  async category({ id, page }) {
    const category = cleanText(id) || 'home';
    const p = pageNumber(page);
    const loaded = await loadList(listUrl(category, p), SITE + '/');
    return {
      items: loaded.items,
      page: p,
      hasMore: loaded.hasMore && loaded.items.length > 0
    };
  },

  async search({ keyword, page }) {
    const q = cleanText(keyword);
    if (!q) return { items: [], page: 1, hasMore: false };
    const p = pageNumber(page);
    const loaded = await loadList(searchUrl(q, p), SITE + '/');
    return {
      items: loaded.items,
      page: p,
      hasMore: loaded.hasMore && loaded.items.length > 0
    };
  },

  async detail({ id }) {
    const url = detailUrl(id);
    const page = await requestPage(url, SITE + '/');
    return parseDetail(page.doc, page.url);
  },

  async play({ id, episodeId }) {
    const url = detailUrl(id);
    const page = await requestPage(url, SITE + '/');
    const body = parseBody(page.doc, page.url);
    const m = String(episodeId || '').match(/^video:(\d+)$/);
    const index = m ? Number(m[1]) : 0;
    const video = body.videos[index] || body.videos[0];
    if (!video) throw host.error('E_PARSE', '正文中没有可用视频');

    const streams = video.urls.slice(0, 8).map(function (streamUrl, i) {
      return {
        name: i === 0 ? '默认线路' : '备用线路 ' + (i + 1),
        url: streamUrl,
        format: 'hls',
        headers: mediaHeaders(page.url)
      };
    });
    return {
      streams: streams,
      expiresAt: Math.floor(Date.now() / 1000) + 300
    };
  }
};
