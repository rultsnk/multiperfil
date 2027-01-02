package com.wrs.multiperfil.web

import com.wrs.multiperfil.Profile
import java.util.TimeZone

/**
 * Construye el JS que sobrescribe la huella digital dentro de cada página.
 * Reglas anti-detección (lo que desarmaba a Yandex/Cloudflare/Turnstile):
 * 1. Las propiedades se definen en los PROTOTIPOS (Navigator.prototype),
 *    no en las instancias: hasOwnProperty() queda limpio como en Chrome real.
 * 2. El idioma se finge en TODAS las APIs Intl y en Date/Number/String,
 *    no solo en navigator.language: la coherencia interna es clave.
 * 3. Pantalla y devicePixelRatio son los REALES del dispositivo (fingirlos
 *    contradice al layout real de la página). Modelo del UA, GPU, núcleos,
 *    RAM y userAgentData son los del MODELO del perfil: cada perfil es un
 *    celular distinto de punta a punta y ninguno revela el teléfono real
 *    (que era idéntico en todos los perfiles y los enlazaba entre sí).
 * 4. Se sigue fingiendo por perfil: zona horaria, idioma, ruido de canvas
 *    y ruido de audio (cada perfil suena distinto).
 * 5. TODA función parcheada responde toString() con "[native code]" y su
 *    nombre real: Intl.DateTimeFormat.toString() ya no delata el parche.
 * 6. La zona horaria del perfil se aplica también a getHours/getDate/getDay
 *    y a Date.toString()/toLocaleString(): ninguna API puede contradecir
 *    a otra (la contradicción interna era lo que prendía las alarmas).
 * 7. WebRTC no se borra (borrarlo es señal clásica de bot): se deja el
 *    constructor real pero sin servidores ICE, así no se puede descubrir
 *    la IP pública y parece una red corporativa restringida.
 * 8. Los getters del prototipo NO llevan setter (Chrome real tampoco lo
 *    tiene) y las fechas inválidas devuelven "Invalid Date" / NaN, igual
 *    que el motor: nada se comporta distinto a lo esperado.
 */
object SpoofScript {

    fun build(profile: Profile): String {
        val fp = profile.fingerprint
        val offsetMin = TimeZone.getTimeZone(fp.timezone)
            .getOffset(System.currentTimeMillis()) / 60000
        val langs = fp.languages.joinToString(",") { "\"$it\"" }
        // Chrome real solo reporta RAM en potencias de 2 (1/2/4/8 GB): un 6
        // (perfiles generados por v2.5-v2.7) es imposible y delata el parche.
        val mem = when (fp.deviceMemory) {
            1, 2, 4, 8 -> fp.deviceMemory
            else -> if (fp.deviceMemory > 4) 8 else 2
        }
        val webRtcBlock = if (fp.blockWebRtc) {
            """
            try {
              // NO se borra RTCPeerConnection (typeof undefined es señal
              // clásica de bot). Se deja el constructor real, pero sin
              // servidores ICE: sin STUN/TURN la página no puede descubrir
              // la IP pública; para el sitio parece una red corporativa
              // o móvil restringida (algo común y verosímil).
              var OrigRTC = window.RTCPeerConnection || window.webkitRTCPeerConnection;
              if (OrigRTC) {
                var StripRTC = function(cfg, constraints){
                  cfg = Object.assign({}, cfg || {});
                  cfg.iceServers = [];
                  return new OrigRTC(cfg, constraints);
                };
                StripRTC.prototype = OrigRTC.prototype;
                window.RTCPeerConnection = native(StripRTC, 'RTCPeerConnection');
                if (window.webkitRTCPeerConnection) {
                  window.webkitRTCPeerConnection = window.RTCPeerConnection;
                }
                var origSetCfg = OrigRTC.prototype.setConfiguration;
                if (origSetCfg) {
                  OrigRTC.prototype.setConfiguration = native(function(cfg2){
                    cfg2 = Object.assign({}, cfg2 || {});
                    cfg2.iceServers = [];
                    return origSetCfg.call(this, cfg2);
                  }, 'setConfiguration');
                }
              }
            } catch (e) {}
            """.trimIndent()
        } else ""

        // Modelo y versión de Android del UA del perfil: se usan en
        // userAgentData (UA-CH) para que NINGUNA API contradiga al UA ni
        // revele el modelo REAL del teléfono (la fuga que enlazaba perfiles).
        val uaM = Regex("Android (\\d+); ([^)]+)").find(fp.userAgent)?.groupValues
        val uaModel = uaM?.getOrNull(2)?.trim().orEmpty()
        val uaAndroid = uaM?.getOrNull(1)?.trim().orEmpty()
        // GPU del MODELO del perfil (perfiles v2.11+). Los perfiles viejos
        // guardan el texto "GPU real del dispositivo": para ellos no se
        // toca WebGL (siguen con la GPU real, que es coherente con su UA).
        val fakeGpu = fp.webglVendor != "GPU real del dispositivo" &&
            fp.webglRenderer != "GPU real del dispositivo" &&
            fp.webglVendor.isNotBlank() && fp.webglRenderer.isNotBlank()

        val uaChBlock = if (uaModel.isNotEmpty()) """
          // ---- userAgentData (UA-CH): modelo del PERFIL, no el real ----
          // El WebView exponía el modelo REAL del teléfono en
          // getHighEntropyValues: contradecía al UA del perfil y enlazaba
          // a TODOS los perfiles al mismo dispositivo. Ahora model y
          // platformVersion son los del UA del perfil; brands, mobile,
          // platform y fullVersionList siguen siendo los REALES del motor
          // (coherentes con el Chrome del UA, que también es real).
          try {
            var uad = navigator.userAgentData;
            if (uad && typeof uad.getHighEntropyValues === 'function') {
              var fakeModel = ${js(uaModel)};
              var fakePlat = ${js(uaAndroid + ".0.0")};
              var origGHEV = uad.getHighEntropyValues.bind(uad);
              var fakeUAD = {
                brands: uad.brands,
                mobile: uad.mobile,
                platform: uad.platform
              };
              fakeUAD.getHighEntropyValues = native(function(hints){
                return origGHEV(hints).then(function(info){
                  try {
                    if (hints && hints.indexOf && hints.indexOf('model') >= 0) {
                      info.model = fakeModel;
                    }
                    if (hints && hints.indexOf && hints.indexOf('platformVersion') >= 0) {
                      info.platformVersion = fakePlat;
                    }
                  } catch (e) {}
                  return info;
                });
              }, 'getHighEntropyValues');
              var uadGet = native(function(){ return fakeUAD; }, 'get userAgentData');
              try {
                Object.defineProperty(navigator, 'userAgentData', {
                  get: uadGet, configurable: true, enumerable: true
                });
              } catch (e) {}
              try {
                Object.defineProperty(Navigator.prototype, 'userAgentData', {
                  get: uadGet, configurable: true, enumerable: true
                });
              } catch (e) {}
            }
          } catch (e) {}
          """.trimIndent() else ""

        val gpuBlock = if (fakeGpu) """
          // ---- WebGL: GPU del MODELO del perfil ----
          // El UNMASKED_VENDOR/RENDERER revelaba la GPU REAL del teléfono,
          // idéntica en todos los perfiles: los enlazaba entre sí. Ahora
          // reporta la GPU que corresponde al modelo del UA del perfil
          // (verificada contra las especificaciones de fábrica de cada uno).
          try {
            var gpuV = ${js(fp.webglVendor)};
            var gpuR = ${js(fp.webglRenderer)};
            var patchGP = function(proto){
              var orig = proto.getParameter;
              proto.getParameter = native(function(p){
                if (p === 37445) { return gpuV; }
                if (p === 37446) { return gpuR; }
                return orig.apply(this, arguments);
              }, 'getParameter');
            };
            if (window.WebGLRenderingContext) { patchGP(WebGLRenderingContext.prototype); }
            if (window.WebGL2RenderingContext) { patchGP(WebGL2RenderingContext.prototype); }
          } catch (e) {}
          """.trimIndent() else ""

        return """
        (function(){
          if (window.__mpSpoofer) { return; }
          // No enumerable: los escáneres de propiedades de window no lo ven.
          Object.defineProperty(window, '__mpSpoofer',
            { value: true, writable: false, enumerable: false });
          // ---- Máscara "código nativo" ----
          // Toda función que parchea este script responde toString() con
          // "[native code]" y con su nombre real, igual que una del motor.
          // Sin esto, un simple Intl.DateTimeFormat.toString() delataba
          // el parche completo (mostraba el código fuente del wrapper).
          var nativeNames = new WeakMap();
          var origFTS = Function.prototype.toString;
          var maskedFTS = function(){
            var n = nativeNames.get(this);
            if (n) { return 'function ' + n + '() { [native code] }'; }
            return origFTS.call(this);
          };
          nativeNames.set(maskedFTS, 'toString');
          Function.prototype.toString = maskedFTS;
          var native = function(fn, name){
            try {
              Object.defineProperty(fn, 'name', { value: name, configurable: true });
            } catch (e) {}
            try { nativeNames.set(fn, name); } catch (e) {}
            return fn;
          };
          // Definir en el PROTOTIPO (como Chrome real), no en la instancia:
          // navigator.hasOwnProperty('language') sigue dando false.
          // Sin setter, igual que el motor: asignar no cambia el valor.
          var defProto = function(proto, prop, value){
            try {
              Object.defineProperty(proto, prop, {
                get: native(function(){ return value; }, 'get ' + prop),
                configurable: true,
                enumerable: true
              });
            } catch (e) {}
          };
          // platform NO se finge: el valor real del WebView ya es el correcto
          // (fingirlo podía contradecir al dispositivo en CPUs armv7).
          defProto(Navigator.prototype, 'language', ${js(fp.locale)});
          defProto(Navigator.prototype, 'languages', Object.freeze([${langs}]));
          defProto(Navigator.prototype, 'hardwareConcurrency', ${fp.hardwareConcurrency});
          defProto(Navigator.prototype, 'deviceMemory', $mem);
          defProto(Navigator.prototype, 'maxTouchPoints', ${fp.maxTouchPoints});
          // Pantalla y devicePixelRatio: valores REALES del dispositivo.
          // Fingirlos contradecía al layout real de la página (innerWidth).
$uaChBlock

          // ---- Canvas: ruido determinista por perfil ----
          // La MISMA semilla arranca en cada llamada: el mismo canvas da
          // siempre el mismo resultado (huella estable), pero toDataURL,
          // toBlob e getImageData aplican el mismo ruido (coherentes
          // entre sí: antes toBlob no existía y getImageData usaba otro
          // patrón, dos contradicciones fáciles de detectar).
          try {
            var origTDU = HTMLCanvasElement.prototype.toDataURL;
            var origTB = HTMLCanvasElement.prototype.toBlob;
            var origGID = CanvasRenderingContext2D.prototype.getImageData;
            var noise = function(data){
              var s = ${fp.canvasSeed};
              for (var i = 0; i < data.length; i += 4) {
                s = (s * 1103515245 + 12345) % 2147483648;
                data[i] = (data[i] + (((s >> 16) % 8) - 4)) & 255;
              }
            };
            var noisedCopy = function(src){
              var c = document.createElement('canvas');
              c.width = src.width || 1; c.height = src.height || 1;
              var x = c.getContext('2d');
              x.drawImage(src, 0, 0);
              var d = origGID.call(x, 0, 0, c.width, c.height);
              noise(d.data);
              x.putImageData(d, 0, 0);
              return c;
            };
            HTMLCanvasElement.prototype.toDataURL = native(function(){
              try { return origTDU.apply(noisedCopy(this), arguments); }
              catch (e) { return origTDU.apply(this, arguments); }
            }, 'toDataURL');
            if (origTB) {
              HTMLCanvasElement.prototype.toBlob = native(function(){
                try { return origTB.apply(noisedCopy(this), arguments); }
                catch (e) { return origTB.apply(this, arguments); }
              }, 'toBlob');
            }
            CanvasRenderingContext2D.prototype.getImageData = native(function(){
              var d = origGID.apply(this, arguments);
              try { noise(d.data); } catch (e) {}
              return d;
            }, 'getImageData');
          } catch (e) {}

$gpuBlock

          // ---- Zona horaria + IDIOMA COMPLETO ----
          // El locale del perfil se aplica a TODAS las APIs Intl, a los
          // getters locales de Date y a toString/toLocaleString de
          // Date/Number/String. La zona horaria del perfil se aplica a
          // getTimezoneOffset, a los getters locales (getHours, getDate...)
          // y a toString/toDateString/toTimeString. Ninguna API puede
          // contradecir a otra: la coherencia interna es todo.
          try {
            var loc = ${js(fp.locale)};
            var tz = ${js(fp.timezone)};
            var javaOff = $offsetMin;   // lo que dice Java (oeste negativo)
            var jsOff = -javaOff;        // lo que DEBE devolver getTimezoneOffset()
            var ao = Math.abs(jsOff);
            var gmtStr = 'GMT' + (jsOff >= 0 ? '-' : '+') +
              ('0' + Math.floor(ao / 60)).slice(-2) + ('0' + (ao % 60)).slice(-2);

            // Fecha desplazada: sus getters UTC dan la hora LOCAL DEL PERFIL.
            var shifted = function(d){ return new Date(d.getTime() + javaOff * 60000); };
            var valid = function(d){ return !isNaN(d.getTime()); };
            var DW = ['Sun','Mon','Tue','Wed','Thu','Fri','Sat'];
            var MO = ['Jan','Feb','Mar','Apr','May','Jun','Jul','Aug','Sep','Oct','Nov','Dec'];
            var p2 = function(n){ return (n < 10 ? '0' : '') + n; };

            var origTZO = Date.prototype.getTimezoneOffset;
            Date.prototype.getTimezoneOffset = native(function(){
              if (!valid(this)) { return origTZO.call(this); }
              return jsOff;
            }, 'getTimezoneOffset');

            // Getters de hora local: leen la fecha desplazada con getters
            // UTC, así devuelven la hora del perfil y no la real del celu.
            var patchGetter = function(name, utcName){
              var orig = Date.prototype[utcName];
              Date.prototype[name] = native(function(){
                return orig.call(shifted(this));
              }, name);
            };
            patchGetter('getDate', 'getUTCDate');
            patchGetter('getDay', 'getUTCDay');
            patchGetter('getFullYear', 'getUTCFullYear');
            patchGetter('getHours', 'getUTCHours');
            patchGetter('getMilliseconds', 'getUTCMilliseconds');
            patchGetter('getMinutes', 'getUTCMinutes');
            patchGetter('getMonth', 'getUTCMonth');
            patchGetter('getSeconds', 'getUTCSeconds');
            // getYear() = año - 1900, igual que el motor.
            var origGY = Date.prototype.getUTCFullYear;
            Date.prototype.getYear = native(function(){
              return origGY.call(shifted(this)) - 1900;
            }, 'getYear');

            // toString/toDateString/toTimeString con la zona del perfil
            // (antes mostraban la zona REAL del dispositivo).
            Date.prototype.toString = native(function(){
              if (!valid(this)) { return 'Invalid Date'; }
              var s = shifted(this);
              return DW[s.getUTCDay()] + ' ' + MO[s.getUTCMonth()] + ' ' +
                s.getUTCDate() + ' ' + s.getUTCFullYear() + ' ' +
                p2(s.getUTCHours()) + ':' + p2(s.getUTCMinutes()) + ':' +
                p2(s.getUTCSeconds()) + ' ' + gmtStr + ' (' + tz + ')';
            }, 'toString');
            Date.prototype.toDateString = native(function(){
              if (!valid(this)) { return 'Invalid Date'; }
              var s = shifted(this);
              return DW[s.getUTCDay()] + ' ' + MO[s.getUTCMonth()] + ' ' +
                s.getUTCDate() + ' ' + s.getUTCFullYear();
            }, 'toDateString');
            Date.prototype.toTimeString = native(function(){
              if (!valid(this)) { return 'Invalid Date'; }
              var s = shifted(this);
              return p2(s.getUTCHours()) + ':' + p2(s.getUTCMinutes()) + ':' +
                p2(s.getUTCSeconds()) + ' ' + gmtStr + ' (' + tz + ')';
            }, 'toTimeString');

            // DateTimeFormat: locale del perfil + zona horaria del perfil.
            var OrigDTF = Intl.DateTimeFormat;
            var PatchedDTF = function(locales, opts){
              if (locales === undefined || locales === null) { locales = [loc]; }
              opts = Object.assign({}, opts);
              if (opts.timeZone === undefined) { opts.timeZone = tz; }
              return new OrigDTF(locales, opts);
            };
            PatchedDTF.prototype = OrigDTF.prototype;
            PatchedDTF.supportedLocalesOf = native(function(){
              return OrigDTF.supportedLocalesOf.apply(OrigDTF, arguments);
            }, 'supportedLocalesOf');
            Intl.DateTimeFormat = native(PatchedDTF, 'DateTimeFormat');
            try { PatchedDTF.prototype.constructor = PatchedDTF; } catch (e) {}

            // El resto de las APIs Intl: mismo locale del perfil por defecto.
            var patchIntl = function(name){
              try {
                var Orig = Intl[name];
                if (!Orig) { return; }
                var Patched = function(locales, opts){
                  if (locales === undefined || locales === null) {
                    return new Orig([loc], opts);
                  }
                  return new Orig(locales, opts);
                };
                Patched.prototype = Orig.prototype;
                Patched.supportedLocalesOf = native(function(){
                  return Orig.supportedLocalesOf.apply(Orig, arguments);
                }, 'supportedLocalesOf');
                Intl[name] = native(Patched, name);
                try { Patched.prototype.constructor = Patched; } catch (e) {}
              } catch (e) {}
            };
            ['NumberFormat','Collator','PluralRules',
             'RelativeTimeFormat','ListFormat','Segmenter',
             'DisplayNames','DurationFormat'].forEach(patchIntl);

            // Date/Number/String también hablan el idioma del perfil, y los
            // toLocale* de Date usan SIEMPRE la zona del perfil (antes
            // formateaban con la zona real: misma hora, dos resultados).
            var withTz = function(o){
              var opts = Object.assign({}, o);
              if (opts.timeZone === undefined) { opts.timeZone = tz; }
              return opts;
            };
            var dTLS = Date.prototype.toLocaleString;
            Date.prototype.toLocaleString = native(function(l, o){
              return dTLS.call(this, (l === undefined || l === null) ? [loc] : l, withTz(o));
            }, 'toLocaleString');
            var dTLDS = Date.prototype.toLocaleDateString;
            Date.prototype.toLocaleDateString = native(function(l, o){
              return dTLDS.call(this, (l === undefined || l === null) ? [loc] : l, withTz(o));
            }, 'toLocaleDateString');
            var dTLTS = Date.prototype.toLocaleTimeString;
            Date.prototype.toLocaleTimeString = native(function(l, o){
              return dTLTS.call(this, (l === undefined || l === null) ? [loc] : l, withTz(o));
            }, 'toLocaleTimeString');
            var nTLS = Number.prototype.toLocaleString;
            Number.prototype.toLocaleString = native(function(l, o){
              return nTLS.call(this, (l === undefined || l === null) ? [loc] : l, o);
            }, 'toLocaleString');
            var sLC = String.prototype.localeCompare;
            String.prototype.localeCompare = native(function(s, l, o){
              return sLC.call(this, s, (l === undefined || l === null) ? [loc] : l, o);
            }, 'localeCompare');
            var sTLLC = String.prototype.toLocaleLowerCase;
            String.prototype.toLocaleLowerCase = native(function(l){
              return sTLLC.call(this, (l === undefined || l === null) ? [loc] : l);
            }, 'toLocaleLowerCase');
            var sTLUC = String.prototype.toLocaleUpperCase;
            String.prototype.toLocaleUpperCase = native(function(l){
              return sTLUC.call(this, (l === undefined || l === null) ? [loc] : l);
            }, 'toLocaleUpperCase');
          } catch (e) {}

          // ---- AudioContext: ruido mínimo, UNA sola vez por buffer ----
          // Si se sumara ruido en cada llamada a getChannelData, la huella
          // cambiaría dentro de la misma página: eso es señal de manipulación.
          try {
            var origGCD = AudioBuffer.prototype.getChannelData;
            var noised = new WeakSet();
            AudioBuffer.prototype.getChannelData = native(function(ch){
              var d = origGCD.apply(this, arguments);
              try {
                if (!noised.has(this)) {
                  noised.add(this);
                  var s = ${fp.canvasSeed};
                  s = (s * 1103515245 + 12345) % 2147483648;
                  if (d.length > 0) {
                    d[0] = d[0] + ((((s >> 16) % 100) / 100) * 2e-7) - 1e-7;
                  }
                }
              } catch (e) {}
              return d;
            }, 'getChannelData');
          } catch (e) {}

          // ---- WebRTC ----
          $webRtcBlock
        })();
        """.trimIndent()
    }

    private fun js(s: String): String =
        "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"")
            .replace("\n", "\\n").replace("\r", "") + "\""
}
