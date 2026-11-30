package com.dew.ytclone.web

import android.net.Uri

/**
 * Ad blocking for the YouTube WebView (Brave/uBlock style):
 * 1) network: block ad / tracking hosts and YouTube ad endpoints
 * 2) document-start script: strip ad data from player responses (json-prune), skip any ad that still shows
 * 3) CSS: hide promoted cards / ad slots in feeds and the watch page
 */
object AdBlock {
    private val blockedHosts = listOf(
        "doubleclick.net", "googlesyndication.com", "googleadservices.com", "google-analytics.com",
        "googletagservices.com", "googletagmanager.com", "imasdk.googleapis.com", "adservice.google.com",
        "pagead2.googlesyndication.com", "static.doubleclick.net", "ad.doubleclick.net",
    )
    private val blockedPaths = listOf(
        "/pagead/", "/api/stats/ads", "/ptracking", "/get_midroll_info", "/youtubei/v1/log_event",
        "/api/stats/qoe?adformat", "/generate_204", "/ad_data_204", "/pcs/activeview", "/csi_204",
    )

    fun shouldBlock(uri: Uri): Boolean {
        val host = uri.host ?: return false
        if (blockedHosts.any { host == it || host.endsWith(".$it") }) return true
        val path = uri.path ?: return false
        if ((host.endsWith("youtube.com") || host.endsWith("google.com")) && blockedPaths.any { path.startsWith(it) || uri.toString().contains(it) }) return true
        return false
    }

    /** Injected at document start in every frame of youtube.com. */
    val script: String = """
(function(){
  if (window.__ytcAdBlock) return; window.__ytcAdBlock = true;
  const AD_KEYS = ['adPlacements','playerAds','adSlots','adBreakHeartbeatParams','adParams'];
  function prune(o){
    try {
      if (!o || typeof o !== 'object') return o;
      for (const k of AD_KEYS) if (k in o) delete o[k];
      if (o.playerResponse) prune(o.playerResponse);
      if (o.playerConfig && o.playerConfig.daiConfig) delete o.playerConfig.daiConfig;
      // feed ads
      const strip = (arr) => Array.isArray(arr) ? arr.filter(i => !(i && (i.adSlotRenderer || (i.richItemRenderer && i.richItemRenderer.content && i.richItemRenderer.content.adSlotRenderer)))) : arr;
      const walk = (x, d) => { if (!x || typeof x !== 'object' || d > 12) return;
        for (const k in x) { const v = x[k]; if (Array.isArray(v)) { x[k] = strip(v); x[k].forEach(e => walk(e, d+1)); } else if (v && typeof v === 'object') walk(v, d+1); } };
      if (o.contents || o.onResponseReceivedActions || o.onResponseReceivedEndpoints) walk(o, 0);
    } catch(e) {}
    return o;
  }
  const origParse = JSON.parse;
  JSON.parse = function(){ return prune(origParse.apply(this, arguments)); };
  const origJson = Response.prototype.json;
  Response.prototype.json = function(){ return origJson.apply(this, arguments).then(prune); };
  for (const name of ['ytInitialPlayerResponse','ytInitialData']) {
    let val; try {
      Object.defineProperty(window, name, { configurable: true, get(){ return val; }, set(v){ val = prune(v); } });
    } catch(e) {}
  }
  // keep playing in background: page always looks visible
  try {
    Object.defineProperty(document, 'hidden', { get(){ return false; } });
    Object.defineProperty(document, 'visibilityState', { get(){ return 'visible'; } });
    document.addEventListener('visibilitychange', e => e.stopImmediatePropagation(), true);
    window.addEventListener('blur', e => e.stopImmediatePropagation(), true);
  } catch(e) {}
  const CSS = `
    ytm-promoted-sparkles-web-renderer, ytm-promoted-video-renderer, ytm-companion-ad-renderer,
    ad-slot-renderer, ytm-ad-slot-renderer, ytd-ad-slot-renderer, ytm-display-ad-renderer,
    ytm-statement-banner-renderer, ytm-paid-content-overlay-renderer, .ytp-ad-overlay-container,
    ytm-rich-item-renderer:has(ad-slot-renderer), ytm-item-section-renderer:has(ad-slot-renderer),
    ytm-companion-slot, #player-ads, .ad-container, .ytm-promoted-sparkles-text-search-renderer,
    ytm-mealbar-promo-renderer, ytm-upsell-dialog-renderer, ytm-brand-video-singleton-renderer,
    .mealbar-promo-renderer, ytm-engagement-panel-section-list-renderer[target-id*="ads"]
    { display: none !important; }
    html.ytc-pip, html.ytc-pip body { background:#000 !important; overflow:hidden !important; }
    html.ytc-pip video { position: fixed !important; inset: 0 !important; width: 100vw !important; height: 100vh !important;
      object-fit: contain !important; z-index: 2147483647 !important; background:#000 !important; left:0 !important; top:0 !important; transform:none !important; }
  `;
  function addCss(){ try {
    const root = document.head || document.documentElement;
    if (!root || document.getElementById('ytc-css')) return;
    const s = document.createElement('style'); s.id = 'ytc-css'; s.textContent = CSS; root.appendChild(s);
  } catch(e) {} }
  addCss(); document.addEventListener('DOMContentLoaded', addCss);
  // skip any ad that still slips through + report playback state to the app
  let last = '';
  setInterval(function(){
    try {
      addCss();
      const v = document.querySelector('video');
      const adShowing = document.querySelector('.ad-showing, .ad-interrupting');
      if (v && adShowing) { v.muted = true; if (isFinite(v.duration)) v.currentTime = v.duration; v.playbackRate = 16; }
      document.querySelectorAll('.ytp-ad-skip-button, .ytp-ad-skip-button-modern, .ytp-skip-ad-button, button.ytp-ad-skip-button-container').forEach(b => b.click());
      if (v && !adShowing && v.playbackRate === 16) { v.playbackRate = 1; v.muted = false; }
      if (window.YTCApp) {
        const title = (document.querySelector('.slim-video-metadata-header h2, .slim-video-information-title, h1, .reel-player-header-renderer h2') || {}).textContent || document.title;
        const ch = (document.querySelector('.slim-owner-channel-name, ytm-slim-owner-renderer .YtmBadgeAndBylineRendererItemByline, .reel-channel-bar-channel-name') || {}).textContent || '';
        const state = JSON.stringify({ playing: !!(v && !v.paused && !v.ended), title: (title||'').trim(), channel: (ch||'').trim(), url: location.href });
        if (state !== last) { last = state; window.YTCApp.onState(state); }
      }
    } catch(e) {}
  }, 300);
})();
""".trimIndent()
}
