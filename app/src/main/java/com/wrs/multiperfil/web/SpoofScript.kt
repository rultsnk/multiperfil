package com.wrs.multiperfil.web

import com.wrs.multiperfil.Profile

object SpoofScript {

    private fun js(s: String): String =
        "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"")
            .replace("\n", "\\n").replace("\r", "")
            .replace("\u2028", "\\u2028").replace("\u2029", "\\u2029") + "\""

    fun build(profile: Profile): String {
        val fp = profile.fingerprint
        val langs = fp.languages.joinToString(",") { js(it) }
        val chromeMajor = Regex("Chrome/(\\d+)").find(fp.userAgent)?.groupValues?.get(1) ?: "131"
        val androidVer = Regex("Android (\\d+)").find(fp.userAgent)?.groupValues?.get(1) ?: "14"
        val model = Regex("Android \\d+; ([^)]+)\\)").find(fp.userAgent)?.groupValues?.get(1)
            ?: fp.deviceModel ?: ""
        val rtc = if (fp.blockWebRtc) {
            "try { window.RTCPeerConnection = undefined; window.webkitRTCPeerConnection = undefined; } catch (e) {}"
        } else ""

        // Chrome real solo reporta la RAM en pasos de potencia de dos
        // (1, 2, 4, 8 GB): un 6 (perfiles creados antes de esta correccion)
        // no existe en Chrome y delata la huella ante los antifraude.
        val mem = when (fp.deviceMemory) {
            1, 2, 4, 8 -> fp.deviceMemory
            else -> if (fp.deviceMemory > 4) 8 else 2
        }

        return """
(function () {
  'use strict';
  var UA = ${js(fp.userAgent)};
  var LOCALE = ${js(fp.locale)};
  var LANGS = [$langs];
  var TZ = ${js(fp.timezone)};
  var GEO_LAT = ${fp.geoLat};
  var GEO_LON = ${fp.geoLon};
  var VENDOR = ${js(fp.webglVendor)};
  var RENDERER = ${js(fp.webglRenderer)};
  var SW = ${fp.screenW};
  var SH = ${fp.screenH};
  var DPR = ${fp.dpr};
  var CORES = ${fp.hardwareConcurrency};
  var MEM = $mem;
  var TOUCH = ${fp.maxTouchPoints};
  var SEED = ${fp.canvasSeed};
  var CM = '${chromeMajor}';
  var UF = '${chromeMajor}.0.0.0';
  var AV = '${androidVer}';
  var MODEL = ${js(model)};

  var origToString = Function.prototype.toString;
  var fakeMap = new WeakMap();
  function native(fn, name) {
    try { fakeMap.set(fn, 'function ' + name + '() { [native code] }'); } catch (e) {}
    return fn;
  }
  Function.prototype.toString = native(function () {
    var s = fakeMap.get(this);
    return s ? s : origToString.call(this);
  }, 'toString');

  function defProto(obj, prop, value) {
    if (!obj) return;
    try {
      Object.defineProperty(obj, prop, {
        get: native(function () { return value; }, 'get ' + prop),
        set: undefined,
        configurable: true,
        enumerable: true
      });
    } catch (e) {
      try { obj[prop] = value; } catch (e2) {}
    }
  }

  // ---- Navigator ----
  defProto(Navigator.prototype, 'userAgent', UA);
  defProto(Navigator.prototype, 'appVersion', UA.replace(/^Mozilla\//, ''));
  defProto(Navigator.prototype, 'platform', 'Linux armv8l');
  defProto(Navigator.prototype, 'vendor', 'Google Inc.');
  defProto(Navigator.prototype, 'language', LOCALE);
  defProto(Navigator.prototype, 'languages', Object.freeze(LANGS.slice()));
  defProto(Navigator.prototype, 'hardwareConcurrency', CORES);
  defProto(Navigator.prototype, 'deviceMemory', MEM);
  defProto(Navigator.prototype, 'maxTouchPoints', TOUCH);
  defProto(Navigator.prototype, 'webdriver', false);
  defProto(Navigator.prototype, 'pdfViewerEnabled', true);

  // ---- UA-CH ----
  try {
    var brands = Object.freeze([
      Object.freeze({ brand: 'Chromium', version: CM }),
      Object.freeze({ brand: 'Google Chrome', version: CM }),
      Object.freeze({ brand: 'Not-A.Brand', version: '99' })
    ]);
    var fulls = Object.freeze([
      Object.freeze({ brand: 'Chromium', version: UF }),
      Object.freeze({ brand: 'Google Chrome', version: UF }),
      Object.freeze({ brand: 'Not-A.Brand', version: '99.0.0.0' })
    ]);
    var highEntropy = function () {
      return Promise.resolve({
        architecture: 'arm',
        bitness: '64',
        brands: brands,
        fullVersionList: fulls,
        mobile: true,
        model: MODEL,
        platform: 'Android',
        platformVersion: AV + '.0.0',
        uaFullVersion: UF,
        wow64: false
      });
    };
    var uaProto = (window.NavigatorUAData && NavigatorUAData.prototype) || null;
    if (uaProto) {
      defProto(uaProto, 'brands', brands);
      defProto(uaProto, 'mobile', true);
      defProto(uaProto, 'platform', 'Android');
      uaProto.getHighEntropyValues = native(highEntropy, 'getHighEntropyValues');
    }
    if (!navigator.userAgentData) {
      defProto(Navigator.prototype, 'userAgentData', Object.freeze({
        brands: brands,
        mobile: true,
        platform: 'Android',
        getHighEntropyValues: native(highEntropy, 'getHighEntropyValues')
      }));
    }
  } catch (e) {}

  // ---- Pantalla ----
  try {
    defProto(window.screen, 'width', SW);
    defProto(window.screen, 'height', SH);
    defProto(window.screen, 'availWidth', SW);
    defProto(window.screen, 'availHeight', SH);
    defProto(window.screen, 'availLeft', 0);
    defProto(window.screen, 'availTop', 0);
    defProto(window.screen, 'colorDepth', 24);
    defProto(window.screen, 'pixelDepth', 24);
    defProto(window, 'devicePixelRatio', DPR);
    defProto(window, 'outerWidth', SW);
    defProto(window, 'outerHeight', SH);
    // innerWidth/clientWidth: en un celular real NUNCA superan a la pantalla.
    // Sin esto, el ancho REAL del telefono podia quedar por encima del
    // screen.width simulado: combinacion imposible en un dispositivo real
    // y senial de bot para Cloudflare.
    defProto(window, 'innerWidth', SW);
    defProto(window, 'innerHeight', SH - 80);
    var patchDoc = function () {
      try {
        var de = document.documentElement;
        if (de) {
          defProto(de, 'clientWidth', SW);
          defProto(de, 'clientHeight', SH - 80);
        }
      } catch (e) {}
    };
    patchDoc();
    document.addEventListener('DOMContentLoaded', patchDoc);
    defProto(window, 'screenX', 0);
    defProto(window, 'screenY', 0);
  } catch (e) {}

  // ---- WebGL: GPU del modelo elegido ----
  try {
    var patchGetParam = function (proto) {
      if (!proto || !proto.getParameter) return;
      var orig = proto.getParameter;
      proto.getParameter = native(function (p) {
        if (p === 0x9245) return VENDOR;
        if (p === 0x9246) return RENDERER;
        return orig.apply(this, arguments);
      }, 'getParameter');
    };
    patchGetParam(window.WebGLRenderingContext && WebGLRenderingContext.prototype);
    patchGetParam(window.WebGL2RenderingContext && WebGL2RenderingContext.prototype);
  } catch (e) {}

  // ---- Canvas: ruido determinístico por perfil ----
  try {
    var prng = (function (seed) {
      var s = seed >>> 0;
      return function () {
        s = (s + 0x6D2B79F5) >>> 0;
        var t = s;
        t = Math.imul(t ^ (t >>> 15), t | 1);
        t ^= t + Math.imul(t ^ (t >>> 7), t | 61);
        return ((t ^ (t >>> 14)) >>> 0) / 4294967296;
      };
    })(SEED);

    var pxNoise = function (x, y) {
      var s = ((x * 73856093) ^ (y * 19349663) ^ SEED) | 0;
      s = Math.imul(s ^ (s >>> 13), 1274126177) | 0;
      return ((s ^ (s >>> 16)) & 1) ? 1 : -1;
    };

    var origGetImageData = CanvasRenderingContext2D.prototype.getImageData;
    CanvasRenderingContext2D.prototype.getImageData = native(function () {
      var img = origGetImageData.apply(this, arguments);
      try {
        var d = img.data, w = img.width;
        for (var i = 0; i < d.length; i += 4) {
          if (d[i + 3] === 0) continue;
          var p = i / 4, x = p % w, y = (p / w) | 0;
          var n = pxNoise(x, y);
          d[i] = Math.max(0, Math.min(255, d[i] + n));
          d[i + 1] = Math.max(0, Math.min(255, d[i + 1] + n));
          d[i + 2] = Math.max(0, Math.min(255, d[i + 2] + n));
        }
      } catch (e) {}
      return img;
    }, 'getImageData');

    var noised = new WeakSet();
    var addNoise = function (canvas) {
      try {
        if (!canvas || noised.has(canvas)) return;
        var w = canvas.width, h = canvas.height;
        if (!w || !h) return;
        var ctx = canvas.getContext('2d');
        if (!ctx) return;
        noised.add(canvas);
        var img = origGetImageData.call(ctx, 0, 0, w, h);
        var d = img.data;
        for (var i = 0; i < d.length; i += 4) {
          if (d[i + 3] === 0) continue;
          var p = i / 4, x = p % w, y = (p / w) | 0;
          var n = pxNoise(x, y);
          d[i] = Math.max(0, Math.min(255, d[i] + n));
          d[i + 1] = Math.max(0, Math.min(255, d[i + 1] + n));
          d[i + 2] = Math.max(0, Math.min(255, d[i + 2] + n));
        }
        ctx.putImageData(img, 0, 0);
      } catch (e) {}
    };

    var origToDataURL = HTMLCanvasElement.prototype.toDataURL;
    HTMLCanvasElement.prototype.toDataURL = native(function () {
      addNoise(this);
      return origToDataURL.apply(this, arguments);
    }, 'toDataURL');
    if (HTMLCanvasElement.prototype.toBlob) {
      var origToBlob = HTMLCanvasElement.prototype.toBlob;
      HTMLCanvasElement.prototype.toBlob = native(function () {
        addNoise(this);
        return origToBlob.apply(this, arguments);
      }, 'toBlob');
    }
  } catch (e) {}

  // ---- AudioContext: offset determinístico ----
  try {
    if (window.AnalyserNode) {
      var origFloat = AnalyserNode.prototype.getFloatFrequencyData;
      AnalyserNode.prototype.getFloatFrequencyData = native(function (arr) {
        origFloat.apply(this, arguments);
        try {
          for (var i = 0; i < arr.length; i++) arr[i] = arr[i] + (prng() - 0.5) * 0.0002;
        } catch (e) {}
      }, 'getFloatFrequencyData');
      var origByte = AnalyserNode.prototype.getByteFrequencyData;
      AnalyserNode.prototype.getByteFrequencyData = native(function (arr) {
        origByte.apply(this, arguments);
        try {
          for (var i = 0; i < arr.length; i++) {
            arr[i] = Math.max(0, Math.min(255, arr[i] + ((prng() < 0.5) ? -1 : 1)));
          }
        } catch (e) {}
      }, 'getByteFrequencyData');
    }
  } catch (e) {}

  // ---- Zona horaria real (respeta DST) ----
  try {
    var OrigDTF = Intl.DateTimeFormat;
    var tzFmt = new OrigDTF('en-US', {
      timeZone: TZ, hourCycle: 'h23',
      year: 'numeric', month: '2-digit', day: '2-digit',
      hour: '2-digit', minute: '2-digit', second: '2-digit'
    });
    var nameFmt = new OrigDTF('en-US', { timeZone: TZ, timeZoneName: 'long' });
    var locFmt = new OrigDTF(LOCALE, { timeZone: TZ });

    var offsetMs = function (d) {
      try {
        var p = {};
        tzFmt.formatToParts(d).forEach(function (x) { if (x.type !== 'literal') p[x.type] = x.value; });
        var asUTC = Date.UTC(+p.year, +p.month - 1, +p.day, +p.hour, +p.minute, +p.second);
        return asUTC - (d.getTime() - d.getMilliseconds());
      } catch (e) { return 0; }
    };
    var tzName = function (d) {
      try {
        var p = nameFmt.formatToParts(d);
        for (var i = 0; i < p.length; i++) if (p[i].type === 'timeZoneName') return p[i].value;
      } catch (e) {}
      return 'GMT';
    };
    var gmtStr = function (d) {
      var total = Math.round(offsetMs(d) / 60000);
      var sign = total >= 0 ? '+' : '-';
      var a = Math.abs(total);
      return 'GMT' + sign + ('0' + Math.floor(a / 60)).slice(-2) + ('0' + (a % 60)).slice(-2);
    };
    var shifted = function (d) { return new Date(d.getTime() + offsetMs(d)); };
    var pad = function (n) { return (n < 10 ? '0' : '') + n; };
    var DAYS = ['Sun', 'Mon', 'Tue', 'Wed', 'Thu', 'Fri', 'Sat'];
    var MONTHS = ['Jan', 'Feb', 'Mar', 'Apr', 'May', 'Jun', 'Jul', 'Aug', 'Sep', 'Oct', 'Nov', 'Dec'];

    var origTZO = Date.prototype.getTimezoneOffset;
    Date.prototype.getTimezoneOffset = native(function () {
      if (isNaN(this.getTime())) return origTZO.call(this);
      return -Math.round(offsetMs(this) / 60000);
    }, 'getTimezoneOffset');

    Date.prototype.toString = native(function () {
      if (isNaN(this.getTime())) return 'Invalid Date';
      var d = shifted(this);
      return DAYS[d.getUTCDay()] + ' ' + MONTHS[d.getUTCMonth()] + ' ' + pad(d.getUTCDate()) + ' ' +
        d.getUTCFullYear() + ' ' + pad(d.getUTCHours()) + ':' + pad(d.getUTCMinutes()) + ':' +
        pad(d.getUTCSeconds()) + ' ' + gmtStr(this) + ' (' + tzName(this) + ')';
    }, 'toString');

    Date.prototype.toDateString = native(function () {
      if (isNaN(this.getTime())) return 'Invalid Date';
      var d = shifted(this);
      return DAYS[d.getUTCDay()] + ' ' + MONTHS[d.getUTCMonth()] + ' ' + pad(d.getUTCDate()) + ' ' +
        d.getUTCFullYear();
    }, 'toDateString');

    Date.prototype.toTimeString = native(function () {
      if (isNaN(this.getTime())) return 'Invalid Date';
      var d = shifted(this);
      return pad(d.getUTCHours()) + ':' + pad(d.getUTCMinutes()) + ':' + pad(d.getUTCSeconds()) +
        ' ' + gmtStr(this) + ' (' + tzName(this) + ')';
    }, 'toTimeString');

    Date.prototype.toLocaleString = native(function () { return locFmt.format(this); }, 'toLocaleString');
    Date.prototype.toLocaleDateString = native(function () {
      return locFmt.format(this).split(',')[0];
    }, 'toLocaleDateString');
    Date.prototype.toLocaleTimeString = native(function () {
      var parts = locFmt.format(this).split(',');
      return parts.length > 1 ? parts[1].trim() : locFmt.format(this);
    }, 'toLocaleTimeString');

    var origResolved = OrigDTF.prototype.resolvedOptions;
    OrigDTF.prototype.resolvedOptions = native(function () {
      var o = origResolved.call(this);
      try { o.timeZone = TZ; o.locale = LOCALE; } catch (e) {}
      return o;
    }, 'resolvedOptions');

    function PatchedDTF(locales, options) {
      var o = options ? Object.assign({}, options) : {};
      if (!o.timeZone) o.timeZone = TZ;
      return new OrigDTF(locales || LOCALE, o);
    }
    PatchedDTF.prototype = OrigDTF.prototype;
    PatchedDTF.supportedLocalesOf = OrigDTF.supportedLocalesOf.bind(OrigDTF);
    Intl.DateTimeFormat = PatchedDTF;

    var OrigNF = Intl.NumberFormat;
    function PatchedNF(locales, options) { return new OrigNF(locales || LOCALE, options); }
    PatchedNF.prototype = OrigNF.prototype;
    PatchedNF.supportedLocalesOf = OrigNF.supportedLocalesOf.bind(OrigNF);
    Intl.NumberFormat = PatchedNF;
  } catch (e) {}

  // ---- Geolocalización del perfil ----
  try {
    var coords = {
      latitude: GEO_LAT,
      longitude: GEO_LON,
      accuracy: 25,
      altitude: null,
      altitudeAccuracy: null,
      heading: null,
      speed: null,
      toJSON: function () { return this; }
    };
    var position = function () {
      return {
        coords: coords,
        timestamp: Date.now(),
        toJSON: function () { return { coords: coords, timestamp: this.timestamp }; }
      };
    };
    var geo = navigator.geolocation;
    if (geo) {
      geo.getCurrentPosition = native(function (ok) {
        setTimeout(function () { try { ok(position()); } catch (e) {} }, 25);
      }, 'getCurrentPosition');
      geo.watchPosition = native(function (ok) {
        setTimeout(function () { try { ok(position()); } catch (e) {} }, 25);
        return setInterval(function () { try { ok(position()); } catch (e) {} }, 2000);
      }, 'watchPosition');
      geo.clearWatch = native(function (id) { clearInterval(id); }, 'clearWatch');
    }
    var origQuery = window.Permissions && Permissions.prototype.query;
    if (origQuery) {
      Permissions.prototype.query = native(function (desc) {
        if (desc && desc.name === 'geolocation') {
          return Promise.resolve({
            state: 'granted',
            onchange: null,
            addEventListener: function () {},
            removeEventListener: function () {},
            dispatchEvent: function () { return true; }
          });
        }
        return origQuery.apply(this, arguments);
      }, 'query');
    }
  } catch (e) {}

  // ---- serviceWorker / credentials / share ----
  try {
    if (!navigator.serviceWorker) {
      var registration = {
        scope: '/',
        active: null, waiting: null, installing: null,
        update: function () { return Promise.resolve(); },
        unregister: function () { return Promise.resolve(true); },
        addEventListener: function () {},
        removeEventListener: function () {},
        showNotification: function () { return Promise.resolve(); },
        getNotifications: function () { return Promise.resolve([]); }
      };
      defProto(Navigator.prototype, 'serviceWorker', Object.freeze({
        controller: null,
        ready: Promise.resolve(registration),
        register: function () { return Promise.resolve(registration); },
        getRegistration: function () { return Promise.resolve(registration); },
        getRegistrations: function () { return Promise.resolve([registration]); },
        addEventListener: function () {},
        removeEventListener: function () {},
        startMessages: function () {}
      }));
    }
    if (!navigator.credentials) {
      defProto(Navigator.prototype, 'credentials', Object.freeze({
        get: function () { return Promise.resolve(null); },
        create: function () { return Promise.resolve(null); },
        store: function () { return Promise.resolve(); },
        preventSilentAccess: function () { return Promise.resolve(); }
      }));
    }
    if (!navigator.share) {
      defProto(Navigator.prototype, 'share', native(function () { return Promise.resolve(); }, 'share'));
      defProto(Navigator.prototype, 'canShare', native(function () { return true; }, 'canShare'));
    }
  } catch (e) {}

  // ---- connection ----
  try {
    if (navigator.connection) {
      var connProto = Object.getPrototypeOf(navigator.connection);
      defProto(connProto, 'effectiveType', '4g');
      defProto(connProto, 'rtt', 100);
      defProto(connProto, 'downlink', 10);
      defProto(connProto, 'saveData', false);
    }
  } catch (e) {}

  // ---- chrome / idioma del documento ----
  try {
    if (!window.chrome) window.chrome = {};
    if (!window.chrome.runtime) window.chrome.runtime = {};
    document.documentElement.lang = LOCALE;
  } catch (e) {}

  // ---- WebRTC ----
  $rtc
})();
""".trimIndent()
    }
}
