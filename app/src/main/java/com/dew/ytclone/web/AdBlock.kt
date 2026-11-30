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
    button[aria-label*="utoplay"], .ytm-autonav-toggle-button-container, ytm-autonav-toggle-button-container,
    .autonav-toggle-button-container, .ytp-autonav-toggle-button-container
    { display: none !important; }
    * { -webkit-tap-highlight-color: transparent !important; }
    body { -webkit-user-select: none; -webkit-touch-callout: none; }
    input, textarea, [contenteditable] { -webkit-user-select: text; }
    ::-webkit-scrollbar { display: none !important; }
    #ytc-bell { position: relative; background: none; border: 0; padding: 12px; color: #fff; display: flex; align-items: center; }
    #ytc-bell svg { width: 24px; height: 24px; fill: currentColor; }
    #ytc-bell span { position: absolute; top: 6px; right: 4px; background: #cc0000; color: #fff; font: 500 11px Roboto, Arial;
      border-radius: 9px; padding: 1px 5px; min-width: 8px; text-align: center; }
    #ytc-back { position: fixed; top: 6px; left: 4px; z-index: 2147483646; background: none; border: 0; padding: 10px; color: #fff; }
    #ytc-back svg { width: 24px; height: 24px; fill: #fff; filter: drop-shadow(0 0 2px rgba(0,0,0,.6)); }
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
  // notifications bell next to search (like the app) + back button on Shorts
  const BELL_D = 'M10 20h4c0 1.1-.9 2-2 2s-2-.9-2-2zm10-2.65V19H4v-1.65l2-1.88v-5.15C6 7.4 7.56 5.1 10 4.34v-.38C10 2.9 10.9 2 12 2s2 .9 2 1.96v.37c2.45.76 4 3.06 4 5.98v5.15l2 1.89zm-1 .65l-2-1.88v-5.47c0-2.47-1.19-4.36-3.13-5.1-1.26-.53-2.64-.5-3.84.03C8.15 6.11 7 7.99 7 10.42v5.47L5 17.77V18h14v-.23z';
  const BACK_D = 'M21 11v1H5.64l6.72 6.72-.71.71-7.93-7.93 7.92-7.92.71.71L5.64 11H21z';
  // YouTube enforces Trusted Types (no innerHTML) -> build icons with DOM APIs
  function icon(d){ const NS = 'http://www.w3.org/2000/svg'; const svg = document.createElementNS(NS, 'svg');
    svg.setAttribute('viewBox', '0 0 24 24'); const path = document.createElementNS(NS, 'path'); path.setAttribute('d', d); svg.appendChild(path); return svg; }
  function ensureUi(){
    try {
      const search = document.querySelector('.topbar-button-search-button');
      let bell = document.getElementById('ytc-bell');
      if (search && !bell) {
        bell = document.createElement('button'); bell.id = 'ytc-bell'; bell.setAttribute('aria-label', 'Notifications');
        bell.onclick = (e) => { e.preventDefault(); e.stopPropagation(); window.YTCApp && window.YTCApp.openNotifications(); };
        bell.appendChild(icon(BELL_D)); const badge = document.createElement('span'); badge.style.display = 'none'; bell.appendChild(badge);
        search.parentElement.insertBefore(bell, search);
      }
      if (bell) {
        const n = window.__ytcUnread || 0; const badge = bell.querySelector('span');
        const t = n > 9 ? '9+' : String(n);
        if (badge && badge.textContent !== t) badge.textContent = t;
        if (badge) badge.style.display = n > 0 ? 'block' : 'none';
      }
      const onShorts = location.pathname.indexOf('/shorts') === 0;
      let back = document.getElementById('ytc-back');
      if (onShorts && !back && document.body) {
        back = document.createElement('button'); back.id = 'ytc-back'; back.setAttribute('aria-label', 'Back');
        back.appendChild(icon(BACK_D));
        back.onclick = (e) => { e.preventDefault(); window.YTCApp ? window.YTCApp.back() : history.back(); };
        document.body.appendChild(back);
      }
      if (back) back.style.display = onShorts ? 'block' : 'none';
    } catch(e) {}
  }
  // background play: Android pauses media when the app is hidden -> resume unless the user paused
  document.addEventListener('pause', function(e){
    const v = e.target;
    if (window.__ytcBg && !window.__ytcUserPause && v && v.tagName === 'VIDEO' && !v.ended) setTimeout(() => v.play().catch(()=>{}), 60);
  }, true);
  document.addEventListener('play', function(){ window.__ytcUserPause = false; }, true);

  // skip any ad that still slips through + report playback state to the app
  let last = '';
  setInterval(function(){
    try {
      addCss(); ensureUi();
      const v = document.querySelector('video');
      const adShowing = document.querySelector('.ad-showing, .ad-interrupting');
      if (v && adShowing) { v.muted = true; if (isFinite(v.duration)) v.currentTime = v.duration; v.playbackRate = 16; }
      document.querySelectorAll('.ytp-ad-skip-button, .ytp-ad-skip-button-modern, .ytp-skip-ad-button, button.ytp-ad-skip-button-container').forEach(b => b.click());
      if (v && !adShowing && v.playbackRate === 16) { v.playbackRate = 1; v.muted = false; }
      // feed previews / autoplay: play with sound
      if (!adShowing && window.__ytcSound !== false) document.querySelectorAll('video').forEach(x => { if (!x.paused && x.muted && !x.__ytcUnmuted) { x.muted = false; x.volume = 1; x.__ytcUnmuted = true; } });
      if (window.YTCApp) {
        const title = (document.querySelector('.slim-video-metadata-header h2, .slim-video-information-title, h1, .reel-player-header-renderer h2') || {}).textContent || document.title;
        const ch = (document.querySelector('.slim-owner-channel-name, ytm-slim-owner-renderer .YtmBadgeAndBylineRendererItemByline, .reel-channel-bar-channel-name') || {}).textContent || '';
        const pc = location.pathname === '/watch' ? (document.querySelector('#player-container-id') || document.querySelector('.player-container') || document.querySelector('#player')) : null;
        const r = pc ? pc.getBoundingClientRect() : null;
        const state = JSON.stringify({ playing: !!(v && !v.paused && !v.ended), title: (title||'').trim(), channel: (ch||'').trim(), url: location.href,
          iw: window.innerWidth, px: r ? Math.round(r.left) : 0, py: r ? Math.round(r.top) : 0, pw: r ? Math.round(r.width) : 0, ph: r ? Math.round(r.height) : 0 });
        if (state !== last) { last = state; window.YTCApp.onState(state); }
      }
    } catch(e) {}
  }, 300);
})();
""".trimIndent()
}
