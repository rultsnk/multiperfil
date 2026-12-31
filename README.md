# MultiPerfil

Navegador Android multi-perfil para operar varias cuentas de marketplace a la
vez (Mercado Libre, Amazon y locales de cada país), cada una como si fuera un
dispositivo distinto y estable.

Todo es **local**: los perfiles viven en el teléfono (`profiles.json`) y nada
se sube a ningún servicio en la nube.

## Qué hace

- **Un perfil por cuenta.** Cada perfil guarda su propia huella digital
  (modelo de celular, idioma, zona horaria, ruido de canvas/audio), su proxy
  y su URL de inicio.
- **Aislamiento real.** Cada perfil corre en su propio proceso de Android con
  su propio directorio de datos de WebView: cookies, localStorage y caché
  jamás se mezclan entre perfiles (adiós al precio en pesos mexicanos publicado
  en el listado de Colombia).
- **Dispositivo estable.** La huella se genera una vez y persiste: la misma
  en cada arranque, distinta entre perfiles. No dispara verificación SMS por
  "dispositivo nuevo".
- **Proxy del país de cada filial.** HTTP o SOCKS5, con o sin usuario y
  contraseña (el puente local agrega la autenticación que el proxy de WebView
  no soporta). WebRTC sin servidores ICE: no filtra la IP real.
- **Coherencia país + huso.** Zona horaria, idioma y locale de todas las APIs
  Intl/Date del perfil siempre coinciden con el país elegido.
- **Descargas que funcionan.** mp4 de clientes, PDF de etiquetas y documentos
  se bajan por el mismo proxy y con las mismas cookies del perfil, y se
  guardan en Descargas con notificación de progreso.
- **Subida de fotos.** El `<input type="file">` de las páginas abre galería o
  cámara desde el mismo perfil.
- **6 cuentas a la vez**, una por slot, sin límite de perfiles guardados.

## Cómo se usa

1. Crear un perfil: nombre, país, estado/provincia, proxy (opcional) y URL
   inicial (p. ej. el panel del marketplace de esa filial).
2. Tocar el perfil, elegir un slot libre y navegar.
3. Para reutilizar un slot con otro perfil, la app avisa y borra los datos
   del slot anterior (no hay mezcla de sesiones).

## Compilar

El workflow de GitHub Actions (`.github/workflows/build.yml`) compila el APK
release en cada push a `main` y lo publica como **release.apk** en la página
de Releases del repo. La primera run genera el keystore de firma y lo
commitea al repo, así todos los releases salen firmados con la misma clave
y se instalan sin desinstalar la versión anterior.

> Nota: el keystore vive en el repo porque es la única forma de firmar
> siempre igual sin configurar secretos a mano. Si algún día el repo pasa a
> privado o querés rotar la clave, movela a GitHub Secrets y ajustá
> `app/build.gradle.kts`. Cambiar la clave obliga a desinstalar la app
> (perdiendo los perfiles guardados) antes de instalar la nueva firma.

Build local: `gradle assembleRelease` (JDK 17, Gradle 8.7, AGP 8.5.2).

## Estructura

- `App.kt` fija el directorio de datos de WebView por proceso (`slotN`).
- `MainActivity` lista perfiles y asigna slots.
- `EditProfileActivity` crea/edita perfiles (país, proxy, huella).
- `FingerprintGenerator` base de celulares reales + países americanos con
  estados y zonas horarias.
- `web/WebSlotActivity` navegador de un slot (proxy, descargas, subidas).
- `web/LocalProxyBridge` puente local con auth hacia el proxy upstream.
- `web/SpoofScript` huella JS coherente (idioma, zona horaria, canvas, audio).
- `web/DownloadEngine` descargas por el proxy del perfil + notificaciones.
