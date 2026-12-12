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
 * 3. Pantalla, devicePixelRatio, UA, GPU y núcleos son los REALES del
 *    dispositivo: valores reales jamás contradicen a innerWidth ni a las
 *    capacidades del motor (fingirlos era la principal señal de bot).
 * 4. Se sigue fingiendo por perfil: zona horaria, idioma, ruido de canvas
 *    y ruido de audio (cada perfil suena distinto).
 */
object SpoofScript {

    fun build(profile: Profile): String {
        val fp = profile.fingerprint
        val offsetMin = TimeZone.getTimeZone(fp.timezone)
            .getOffset(System.currentTimeMillis()) / 60000
        val langs = fp.languages.joinToString(",") { "\"$it\"" }
        val webRtcBlock = if (fp.blockWebRtc) {
            """
            try {
                delete window.RTCPeerConnection;
                delete window.webkitRTCPeerConnection;
                window.RTCPeerConnection = undefined;
                window.webkitRTCPeerConnection = undefined;
            } catch (e) {}
            """.trimIndent()
        } else ""

        return """
        (function(){
          if (window.__mpSpoofer) { return; }
          window.__mpSpoofer = true;
          // Definir en el PROTOTIPO (como Chrome real), no en la instancia:
          // navigator.hasOwnProperty('language') sigue dando false.
          var defProto = function(proto, prop, value){
            try {
              Object.defineProperty(proto, prop, {
                get: function(){ return value; },
                set: function(){},
                configurable: true,
                enumerable: true
              });
            } catch (e) {}
          };
          defProto(Navigator.prototype, 'platform', ${js(fp.platform)});
          defProto(Navigator.prototype, 'language', ${js(fp.locale)});
          defProto(Navigator.prototype, 'languages', [${langs}]);
          defProto(Navigator.prototype, 'hardwareConcurrency', ${fp.hardwareConcurrency});
          defProto(Navigator.prototype, 'deviceMemory', ${fp.deviceMemory});
          defProto(Navigator.prototype, 'maxTouchPoints', ${fp.maxTouchPoints});
          // Pantalla, devicePixelRatio, UA y GPU: valores REALES del
          // dispositivo. Fingirlos contradecía a innerWidth y al motor.

          // ---- Canvas: ruido determinista por perfil ----
          try {
            var origTDU = HTMLCanvasElement.prototype.toDataURL;
            HTMLCanvasElement.prototype.toDataURL = function(){
              try {
                var s = ${fp.canvasSeed};
                var c = document.createElement('canvas');
                c.width = this.width || 1; c.height = this.height || 1;
                var x = c.getContext('2d');
                x.drawImage(this, 0, 0);
                var d = x.getImageData(0, 0, c.width, c.height);
                for (var i = 0; i < d.data.length; i += 4) {
                  s = (s * 9301 + 49297) % 233280;
                  d.data[i] = (d.data[i] + (s % 2)) & 255;
                }
                x.putImageData(d, 0, 0);
                return origTDU.apply(c, arguments);
              } catch (e) { return origTDU.apply(this, arguments); }
            };
            var origGID = CanvasRenderingContext2D.prototype.getImageData;
            CanvasRenderingContext2D.prototype.getImageData = function(){
              var d = origGID.apply(this, arguments);
              try {
                var s = ${fp.canvasSeed};
                for (var i = 0; i < Math.min(d.data.length, 16); i += 4) {
                  s = (s * 9301 + 49297) % 233280;
                  d.data[i] = (d.data[i] + (s % 2)) & 255;
                }
              } catch (e) {}
              return d;
            };
          } catch (e) {}

          // ---- WebGL: GPU REAL del dispositivo ----
          // Ya no se finge vendor/renderer: la GPU real es siempre coherente
          // con el modelo del UA y con el rendimiento observado por la página.

          // ---- Zona horaria + IDIOMA COMPLETO ----
          // El locale del perfil se aplica a TODAS las APIs Intl y a
          // Date/Number/String, no solo a navigator.language. Así ningún
          // detector encuentra "navigator dice en-US pero Intl dice es-AR".
          try {
            var loc = ${js(fp.locale)};
            var off = $offsetMin;
            Date.prototype.getTimezoneOffset = function(){ return off; };

            // DateTimeFormat: locale del perfil + zona horaria del perfil.
            var OrigDTF = Intl.DateTimeFormat;
            function PatchedDTF(locales, opts){
              if (locales === undefined || locales === null) { locales = [loc]; }
              opts = Object.assign({}, opts);
              if (!('timeZone' in opts)) { opts.timeZone = ${js(fp.timezone)}; }
              return new OrigDTF(locales, opts);
            }
            PatchedDTF.prototype = OrigDTF.prototype;
            PatchedDTF.supportedLocalesOf = function(){
              return OrigDTF.supportedLocalesOf.apply(OrigDTF, arguments);
            };
            Intl.DateTimeFormat = PatchedDTF;

            // El resto de las APIs Intl: mismo locale del perfil por defecto.
            var patchIntl = function(name){
              try {
                var Orig = Intl[name];
                if (!Orig) { return; }
                function Patched(locales, opts){
                  if (locales === undefined || locales === null) {
                    return new Orig([loc], opts);
                  }
                  return new Orig(locales, opts);
                }
                Patched.prototype = Orig.prototype;
                Patched.supportedLocalesOf = function(){
                  return Orig.supportedLocalesOf.apply(Orig, arguments);
                };
                Intl[name] = Patched;
              } catch (e) {}
            };
            ['NumberFormat','Collator','PluralRules',
             'RelativeTimeFormat','ListFormat','Segmenter'].forEach(patchIntl);

            // Date/Number/String también hablan el idioma del perfil.
            var dTLS = Date.prototype.toLocaleString;
            Date.prototype.toLocaleString = function(l, o){
              return dTLS.call(this, l === undefined ? [loc] : l, o);
            };
            var dTLDS = Date.prototype.toLocaleDateString;
            Date.prototype.toLocaleDateString = function(l, o){
              return dTLDS.call(this, l === undefined ? [loc] : l, o);
            };
            var dTLTS = Date.prototype.toLocaleTimeString;
            Date.prototype.toLocaleTimeString = function(l, o){
              return dTLTS.call(this, l === undefined ? [loc] : l, o);
            };
            var nTLS = Number.prototype.toLocaleString;
            Number.prototype.toLocaleString = function(l, o){
              return nTLS.call(this, l === undefined ? [loc] : l, o);
            };
            var sLC = String.prototype.localeCompare;
            String.prototype.localeCompare = function(s, l, o){
              return sLC.call(this, s, l === undefined ? [loc] : l, o);
            };
          } catch (e) {}

          // ---- AudioContext: ruido mínimo ----
          try {
            var origGCD = AudioBuffer.prototype.getChannelData;
            AudioBuffer.prototype.getChannelData = function(ch){
              var d = origGCD.apply(this, arguments);
              try {
                var s = ${fp.canvasSeed};
                s = (s * 9301 + 49297) % 233280;
                if (d.length > 0) { d[0] = d[0] + (s / 233280) * 1e-7; }
              } catch (e) {}
              return d;
            };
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
