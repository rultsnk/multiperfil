package com.wrs.multiperfil.web

import com.wrs.multiperfil.Profile
import java.util.TimeZone

/** Construye el JS que sobrescribe la huella digital dentro de cada página. */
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
          var def = function(o, p, v){
            try { Object.defineProperty(o, p, { get: function(){ return v; }, configurable: true, enumerable: true }); } catch (e) {}
          };
          def(navigator, 'platform', ${js(fp.platform)});
          def(navigator, 'language', ${js(fp.locale)});
          def(navigator, 'languages', [${langs}]);
          def(navigator, 'hardwareConcurrency', ${fp.hardwareConcurrency});
          def(navigator, 'deviceMemory', ${fp.deviceMemory});
          def(navigator, 'maxTouchPoints', ${fp.maxTouchPoints});
          def(screen, 'width', ${fp.screenW});
          def(screen, 'height', ${fp.screenH});
          def(screen, 'availWidth', ${fp.screenW});
          def(screen, 'availHeight', ${fp.screenH});
          def(screen, 'colorDepth', 24);
          def(screen, 'pixelDepth', 24);
          def(window, 'devicePixelRatio', ${fp.dpr});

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

          // ---- WebGL: vendor y renderer del perfil ----
          try {
            var gpPatch = function(orig){
              return function(p){
                if (p === 0x9245 || p === 0x1F00) { return ${js(fp.webglVendor)}; }
                if (p === 0x9246 || p === 0x1F01) { return ${js(fp.webglRenderer)}; }
                return orig.apply(this, arguments);
              };
            };
            WebGLRenderingContext.prototype.getParameter = gpPatch(WebGLRenderingContext.prototype.getParameter);
            if (window.WebGL2RenderingContext) {
              WebGL2RenderingContext.prototype.getParameter = gpPatch(WebGL2RenderingContext.prototype.getParameter);
            }
          } catch (e) {}

          // ---- Zona horaria ----
          try {
            var off = $offsetMin;
            Date.prototype.getTimezoneOffset = function(){ return off; };
            var OrigDTF = Intl.DateTimeFormat;
            function PatchedDTF(loc, opts){
              opts = Object.assign({}, opts);
              if (!('timeZone' in opts)) { opts.timeZone = ${js(fp.timezone)}; }
              return new OrigDTF(loc, opts);
            }
            PatchedDTF.prototype = OrigDTF.prototype;
            PatchedDTF.supportedLocalesOf = function(){
              return OrigDTF.supportedLocalesOf.apply(OrigDTF, arguments);
            };
            Intl.DateTimeFormat = PatchedDTF;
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
