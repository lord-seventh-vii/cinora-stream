// Plexo plugin helpers. These are loaded before every plugin script.
// Available to plugins:  http.get(url)  http.getH(url, headersJsonText)

function decodeHtml(s) {
  return (s || "")
    .replace(/&amp;/g, "&")
    .replace(/&quot;/g, '"')
    .replace(/&#0?39;/g, "'")
    .replace(/&apos;/g, "'")
    .replace(/&lt;/g, "<")
    .replace(/&gt;/g, ">")
    .replace(/&nbsp;/g, " ");
}

// Read one attribute (name="value") out of an HTML tag string.
function attr(tag, name) {
  if (!tag) return "";
  var m = tag.match(new RegExp("(?:^|\\s)" + name + '="([^"]*)"'));
  return m ? decodeHtml(m[1]) : "";
}

function absUrl(base, u) {
  if (!u) return "";
  u = decodeHtml(u).replace(/\\\//g, "/");
  if (u.indexOf("http") === 0) return u;
  if (u.indexOf("//") === 0) return "https:" + u;
  var m = base.match(/^(https?:\/\/[^\/]+)/);
  if (!m) return u;
  if (u.charAt(0) === "/") return m[1] + u;
  return m[1] + "/" + u;
}

// Download a page. headers is an optional object, e.g. {Cookie: "a=1"}.
var __pages = {};
function getPage(url, headers) {
  var body = http.getH(url, JSON.stringify(headers || {}));
  // Remember full web pages (not playlists) so channel/actor info can be read without a second download.
  if (body.length > 4000 && body.indexOf("#EXTM3U") !== 0) __pages[url] = body;
  return body;
}

// "12:34" -> 754, "1:02:03" -> 3723, "12 min" -> 720, "1h 5min" -> 3900, 90 -> 90
function toSeconds(v) {
  if (typeof v === "number") return v;
  var s = String(v || "").trim();
  if (!s) return 0;
  if (/^\d+$/.test(s)) return parseInt(s, 10);
  if (s.indexOf(":") !== -1) {
    var p = s.split(":");
    var t = 0;
    for (var i = 0; i < p.length; i++) t = t * 60 + (parseInt(p[i], 10) || 0);
    return t;
  }
  var h = s.match(/(\d+)\s*h/i);
  var m = s.match(/(\d+)\s*min/i);
  var sec = s.match(/(\d+)\s*sec/i);
  return (h ? parseInt(h[1], 10) * 3600 : 0) +
    (m ? parseInt(m[1], 10) * 60 : 0) +
    (sec ? parseInt(sec[1], 10) : 0);
}

// Pick the first real picture link out of some HTML.
function findThumb(chunk, base) {
  var imgs = chunk.match(/<img\b[^>]*>/g) || [];
  var names = ["data-mediumthumb", "data-thumb_url", "data-src", "data-image", "src"];
  for (var n = 0; n < names.length; n++) {
    for (var i = 0; i < imgs.length; i++) {
      var v = absUrl(base || "", attr(imgs[i], names[n]));
      if (v.indexOf("http") === 0 && /\.(jpe?g|webp|png)/i.test(v) && v.indexOf("blank") === -1) {
        return v;
      }
    }
  }
  return "";
}

// Find every direct media link (mp4 / m3u8) written anywhere in a page.
function findMediaUrls(html) {
  var text = html.replace(/\\u0026/g, "&").replace(/\\\//g, "/");
  var re = /https?:\/\/[^"'\s<>\\]+?\.(?:m3u8|mp4)(?:\?[^"'\s<>\\]*)?/g;
  var out = [];
  var seen = {};
  var m;
  while ((m = re.exec(text)) !== null) {
    var u = decodeHtml(m[0]);
    if (!seen[u]) {
      seen[u] = true;
      out.push(u);
    }
  }
  return out;
}

function heightOf(s) {
  var m = String(s || "").match(/(?:^|[^\d])(144|240|360|480|540|576|720|1080|1440|2160|4320)\s*p?(?:[^\d]|$)/);
  return m ? parseInt(m[1], 10) : 0;
}

// ---- Shared by the XVideos / XNXX style sites ----

// Results are blocks starting with <div id="video_12345" ...>
function tubeList(html, base) {
  var out = [];
  var seen = {};
  var parts = html.split('<div id="video_');
  for (var i = 1; i < parts.length; i++) {
    var chunk = parts[i].slice(0, 4000);
    var idm = chunk.match(/^([A-Za-z0-9_]+)"/);
    var a = chunk.match(/<a\s+href="(\/video[^"#]+)"[^>]*?title="([^"]*)"/);
    if (!a) continue;
    var url = absUrl(base, a[1]);
    if (seen[url]) continue;
    seen[url] = true;
    var dur = 0;
    var dm1 = chunk.match(/class="duration"[^>]*>\s*([^<]+?)\s*</);
    if (dm1) {
      dur = toSeconds(dm1[1]);
    } else {
      var dm2 = chunk.match(/(?:\d+\s*h\s*)?(?:\d+\s*min|\d+\s*sec)/);
      if (dm2) dur = toSeconds(dm2[0]);
    }
    out.push({
      id: idm ? idm[1] : url,
      title: decodeHtml(a[2]),
      thumb: findThumb(chunk, base),
      duration: dur,
      url: url
    });
  }
  return out;
}

// Video pages call html5player.setVideoUrlLow('..'), setVideoUrlHigh('..'), setVideoHLS('..')
function tubeStreams(html) {
  function grab(name) {
    var m = html.match(new RegExp("html5player\\." + name + "\\(\\s*['\"]([^'\"]+)['\"]"));
    return m ? m[1] : "";
  }
  var high = grab("setVideoUrlHigh");
  var low = grab("setVideoUrlLow");
  var hls = grab("setVideoHLS");
  var out = [];
  if (high) out.push({ label: "High MP4", url: high });
  if (hls) out.push({ label: "Auto (HLS)", url: hls });
  if (low) out.push({ label: "Low MP4", url: low });
  if (out.length === 0) throw new Error("No video links found (removed or blocked)");
  return out;
}

// ---- Shared by the other tube sites (RedTube, YouPorn, Tube8, SpankBang, Eporner) ----

// Pull a JSON array/object out of a page, starting at the first "[" or "{" after `re` matches.
function jsonAfter(html, re) {
  var m = re.exec(html);
  if (!m) return null;
  var i = m.index + m[0].length;
  while (i < html.length && html.charAt(i) !== "[" && html.charAt(i) !== "{") i++;
  var open = html.charAt(i);
  var close = open === "[" ? "]" : "}";
  var depth = 0, inStr = false, esc = false;
  for (var j = i; j < html.length; j++) {
    var c = html.charAt(j);
    if (inStr) {
      if (esc) esc = false;
      else if (c === "\\") esc = true;
      else if (c === '"') inStr = false;
      continue;
    }
    if (c === '"') inStr = true;
    else if (c === open) depth++;
    else if (c === close) {
      depth--;
      if (depth === 0) {
        var txt = html.slice(i, j + 1);
        try { return JSON.parse(txt); } catch (e) {}
        try { return JSON.parse(txt.replace(/'/g, '"')); } catch (e2) { return null; }
      }
    }
  }
  return null;
}

// Generic result list: every <a href="..."> whose href matches hrefRe becomes one result.
// The title/thumbnail/duration are read from the markup right around the link.
function anchorList(html, base, hrefRe) {
  var out = [];
  var seen = {};
  var re = /<a\b[^>]*>/g;
  var m;
  while ((m = re.exec(html)) !== null) {
    var href = attr(m[0], "href");
    if (!href || !hrefRe.test(href)) continue;
    var url = absUrl(base, href);
    if (seen[url]) continue;
    var chunk = html.slice(m.index, m.index + 1800);
    var img = (chunk.match(/<img\b[^>]*>/) || [""])[0];
    var title = attr(m[0], "title") || attr(img, "alt") || attr(img, "title");
    if (!title) {
      var t = chunk.match(/class="[^"]*title[^"]*"[^>]*>\s*(?:<a[^>]*>)?\s*([^<]{3,})</);
      title = t ? decodeHtml(t[1]).trim() : "";
    }
    if (!title) continue;
    var thumb = findThumb(chunk, base);
    if (!thumb) continue;
    var dm = chunk.match(/>\s*((?:\d{1,2}:)?\d{1,2}:\d{2})\s*</) || chunk.match(/>\s*(\d+\s*(?:min|sec))\s*</i);
    seen[url] = true;
    out.push({
      id: url,
      title: title,
      thumb: thumb,
      duration: dm ? toSeconds(dm[1]) : 0,
      url: url
    });
  }
  return out;
}

// Pages built like Pornhub: a mediaDefinition(s) list, where an entry may point to another
// link that returns the real quality list.
function mediaDefinitionStreams(html, base, headers) {
  var defs = jsonAfter(html, /"?mediaDefinitions?"?\s*[:=]\s*(?=[\[{])/);
  if (!defs) return [];
  if (!Array.isArray(defs)) defs = [defs];
  var cands = [];
  function add(u, q, fmt) {
    if (!u) return;
    cands.push({ url: absUrl(base, u), q: parseInt(Array.isArray(q) ? q[0] : q, 10) || 0,
                 fmt: fmt || (u.indexOf(".m3u8") !== -1 || u.indexOf("/hls") !== -1 ? "hls" : "mp4") });
  }
  for (var i = 0; i < defs.length; i++) {
    var d = defs[i];
    if (!d || !d.videoUrl) continue;
    var link = absUrl(base, d.videoUrl);
    if (d.remote || link.indexOf("get_media") !== -1 || link.indexOf("/media/") !== -1) {
      try {
        var list = JSON.parse(getPage(link, headers));
        for (var j = 0; j < list.length; j++) add(list[j].videoUrl, list[j].quality, list[j].format);
      } catch (e) {}
    } else {
      add(link, d.quality, d.format);
    }
  }
  var mp4 = cands.filter(function (c) { return c.fmt === "mp4"; }).sort(function (a, b) { return b.q - a.q; });
  var hls = cands.filter(function (c) { return c.fmt === "hls"; }).sort(function (a, b) { return b.q - a.q; });
  var out = [];
  mp4.forEach(function (c) { out.push({ label: c.q ? c.q + "p" : "MP4", url: c.url }); });
  if (hls.length) out.push({ label: "Auto (HLS)", url: hls[0].url });
  return out;
}

// Last resort for any video page: use whatever direct mp4 / m3u8 links are written in it.
function anyStreams(html) {
  var urls = findMediaUrls(html);
  var out = [];
  var mp4 = urls.filter(function (u) { return u.indexOf(".mp4") !== -1; });
  var hls = urls.filter(function (u) { return u.indexOf(".m3u8") !== -1; });
  mp4.sort(function (a, b) { return heightOf(b) - heightOf(a); });
  mp4.forEach(function (u) { out.push({ label: heightOf(u) ? heightOf(u) + "p" : "MP4", url: u }); });
  if (hls.length) out.push({ label: "Auto (HLS)", url: hls[0] });
  if (out.length === 0) throw new Error("No video links found (removed, premium-only, or blocked)");
  return out;
}

// Reads an HLS master playlist and returns one entry per quality (e.g. 240p ... 1080p).
function hlsVariants(masterUrl, headers) {
  var out = [];
  var text;
  try { text = getPage(masterUrl, headers); } catch (e) { return out; }
  if (text.indexOf("#EXT-X-STREAM-INF") === -1) return out;
  var lines = text.split(/\r?\n/);
  for (var i = 0; i < lines.length; i++) {
    var l = lines[i];
    if (l.indexOf("#EXT-X-STREAM-INF") !== 0) continue;
    var res = l.match(/RESOLUTION=(\d+)x(\d+)/);
    var bw = l.match(/BANDWIDTH=(\d+)/);
    var next = "";
    for (var j = i + 1; j < lines.length; j++) {
      if (lines[j] && lines[j].charAt(0) !== "#") { next = lines[j].trim(); break; }
    }
    if (!next) continue;
    var h = res ? Math.min(parseInt(res[1], 10), parseInt(res[2], 10)) : 0;
    out.push({ h: h, bw: bw ? parseInt(bw[1], 10) : 0, url: absUrl(masterUrl, next) });
  }
  return out;
}

// Every add-on's getStream goes through this: all available qualities, best first,
// from direct files and from HLS playlists, plus an automatic-quality HLS entry last.
function finalizeStreams(list) {
  var items = [];
  var seenUrl = {};
  var autoHls = null;
  for (var i = 0; i < list.length; i++) {
    var e = list[i];
    if (!e || !e.url || seenUrl[e.url]) continue;
    seenUrl[e.url] = true;
    var isHls = e.url.indexOf(".m3u8") !== -1;
    if (isHls) {
      var vars = hlsVariants(e.url);
      if (!autoHls) autoHls = e.url;
      for (var v = 0; v < vars.length; v++) {
        if (seenUrl[vars[v].url]) continue;
        seenUrl[vars[v].url] = true;
        items.push({ h: vars[v].h || vars[v].bw / 10000, label: vars[v].h ? vars[v].h + "p" : "HLS", url: vars[v].url, hls: true });
      }
    } else {
      var real = heightOf(e.label) || heightOf(e.url);
      var guess = real || (/high|hd/i.test(e.label || "") ? 480 : (/low/i.test(e.label || "") ? 240 : 0));
      items.push({ h: guess, label: real ? real + "p" : (e.label || "MP4"), url: e.url, hls: false });
    }
  }
  // One entry per resolution: prefer a direct file over an HLS rendition of the same height.
  items.sort(function (a, b) { return b.h - a.h || (a.hls ? 1 : 0) - (b.hls ? 1 : 0); });
  var out = [];
  var seenLabel = {};
  for (var k = 0; k < items.length; k++) {
    if (seenLabel[items[k].label]) continue;
    seenLabel[items[k].label] = true;
    out.push({ label: items[k].label, url: items[k].url });
  }
  if (autoHls) out.push({ label: "Auto", url: autoHls });
  if (out.length === 0) throw new Error("No video links found (removed, premium-only, or blocked)");
  return out;
}

// ---- Channels, actors and previews (shared by all site add-ons) ----

var CHANNEL_PATH = "(?:channels?|users?|profiles?|uploaders?|creators?|c|u|studios?|sites?|model-channels?|uservids)";
var ACTOR_PATH = "(?:pornstars?|models?|actors?|actresses|stars?|performers?)";

function textOf(html) {
  return decodeHtml(String(html || "").replace(/<[^>]*>/g, " ").replace(/\s+/g, " ").trim());
}

function linkMatches(html, pathGroup, max) {
  var re = new RegExp('<a\\b[^>]*href="([^"]*/' + pathGroup + '/[^"#?/]+[^"#]*)"[^>]*>([\\s\\S]{0,240}?)</a>', "gi");
  var out = [];
  var m;
  while ((m = re.exec(html)) !== null && out.length < max) {
    var name = attr(m[0], "title") || textOf(m[2]);
    name = name.replace(/\s*\(?\d[\d.,kKmM]*\s*(?:videos?|subscribers?|followers?)?\)?\s*$/i, "").trim();
    if (!name || name.length > 60 || /^(?:\d+|videos?|more|all|view|see)\b/i.test(name)) continue;
    out.push({ name: name, href: m[1] });
  }
  return out;
}

// First uploader/channel link found in a block of html.
function creatorIn(chunk, base) {
  var found = linkMatches(chunk, CHANNEL_PATH, 1);
  if (found.length === 0) found = linkMatches(chunk, ACTOR_PATH, 1);
  return found.length ? { name: found[0].name, url: absUrl(base, found[0].href) } : { name: "", url: "" };
}

// A short muted preview clip (mp4/webm) advertised next to a thumbnail, if there is one.
function previewIn(chunk, base) {
  var m = chunk.match(/data-(?:preview|mediabook|previewvideo|video-preview|trailer|mp4|webm|video_url)\w*="(https?:[^"]+?\.(?:mp4|webm)[^"]*)"/i) ||
          chunk.match(/(?:data-[\w-]*preview[\w-]*|data-mediabook)="([^"]+)"/i);
  if (!m) return "";
  var u = decodeHtml(m[1]).replace(/\\\//g, "/");
  return /\.(?:mp4|webm)/i.test(u) ? absUrl(base, u) : "";
}

// Adds channel + preview info to list results by looking at the html around each result.
function attachExtras(list, html, base) {
  for (var i = 0; i < list.length; i++) {
    var it = list[i];
    if (it.creator && it.creatorUrl && it.preview) continue;
    var path = String(it.url || "").replace(/^https?:\/\/[^\/]+/, "");
    var idx = path ? html.indexOf(path) : -1;
    if (idx < 0 && it.id) idx = html.indexOf(String(it.id));
    if (idx < 0) continue;
    var chunk = html.slice(Math.max(0, idx - 100), idx + 2200);
    if (!it.creator || !it.creatorUrl) {
      var c = creatorIn(chunk, base);
      if (c.name) { it.creator = it.creator || c.name; it.creatorUrl = it.creatorUrl || c.url; }
    }
    if (!it.preview) it.preview = previewIn(chunk, base);
  }
  return list;
}

// Channel + cast of the video page that was just opened by getStream().
function pageInfo(url) {
  var html = __pages[url] || "";
  var base = (url.match(/^https?:\/\/[^\/]+/) || [""])[0];
  var out = { creator: "", creatorUrl: "", actors: [] };
  var ld = html.match(/"(?:author|uploader|creator)"\s*:\s*\{[^{}]*?"name"\s*:\s*"([^"]+)"(?:[^{}]*?"url"\s*:\s*"([^"]+)")?/);
  if (ld) { out.creator = decodeHtml(ld[1]); out.creatorUrl = ld[2] ? absUrl(base, ld[2].replace(/\\\//g, "/")) : ""; }
  if (!out.creator || !out.creatorUrl) {
    var c = linkMatches(html, CHANNEL_PATH, 1);
    if (c.length) { out.creator = out.creator || c[0].name; out.creatorUrl = out.creatorUrl || absUrl(base, c[0].href); }
  }
  var a = linkMatches(html, ACTOR_PATH, 12);
  var seen = {};
  for (var i = 0; i < a.length; i++) {
    var key = a[i].name.toLowerCase();
    if (seen[key]) continue;
    seen[key] = true;
    out.actors.push({ name: a[i].name, url: absUrl(base, a[i].href) });
  }
  if (!out.creator && out.actors.length) { out.creator = out.actors[0].name; out.creatorUrl = out.actors[0].url; }
  return out;
}

// Page N of a channel / actor listing.
function withPage(url, page) {
  if (!page || page <= 1) return url;
  if (typeof pageUrl === "function") return pageUrl(url, page);
  return url + (url.indexOf("?") === -1 ? "?" : "&") + "page=" + page;
}
