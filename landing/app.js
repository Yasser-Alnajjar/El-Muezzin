(function () {
  "use strict";

  var cfg = window.MUEZZIN_CONFIG || {};
  var KEYS = ["download_url", "app_version", "apk_size"];
  var states = ["loading", "error", "missing", "ready"];

  function show(name) {
    states.forEach(function (s) {
      document.getElementById("state-" + s).hidden = s !== name;
    });
  }

  function isConfigured() {
    return /^https:\/\/[^/]+\.supabase\.co\/?$/.test(cfg.SUPABASE_URL || "") &&
      cfg.SUPABASE_ANON_KEY && cfg.SUPABASE_ANON_KEY.indexOf("YOUR-") !== 0;
  }

  function safeUrl(value) {
    try {
      var u = new URL(value);
      return u.protocol === "https:" ? u.href : null;
    } catch (e) {
      return null;
    }
  }

  function load() {
    show("loading");

    if (!isConfigured()) { show("error"); return; }

    var endpoint = cfg.SUPABASE_URL.replace(/\/$/, "") +
      "/rest/v1/app_settings?select=key,value&key=in.(" + KEYS.join(",") + ")";

    var ctrl = new AbortController();
    var timer = setTimeout(function () { ctrl.abort(); }, 10000);

    fetch(endpoint, {
      signal: ctrl.signal,
      cache: "no-store",
      headers: {
        apikey: cfg.SUPABASE_ANON_KEY,
        Authorization: "Bearer " + cfg.SUPABASE_ANON_KEY,
      },
    })
      .then(function (res) {
        if (!res.ok) throw new Error("HTTP " + res.status);
        return res.json();
      })
      .then(function (rows) {
        var data = {};
        rows.forEach(function (r) { data[r.key] = r.value; });

        var url = data.download_url ? safeUrl(data.download_url.trim()) : null;
        if (!url) { show("missing"); return; }

        document.getElementById("download").href = url;

        var parts = [];
        if (data.app_version) parts.push("الإصدار " + data.app_version);
        if (data.apk_size) parts.push("الحجم " + data.apk_size);
        document.getElementById("meta").textContent = parts.join(" · ");

        show("ready");
      })
      .catch(function () { show("error"); })
      .finally(function () { clearTimeout(timer); });
  }

  document.getElementById("retry").addEventListener("click", load);
  load();
})();
