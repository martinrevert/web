# AGENTS.md — Guía para Agentes IA (`martinrevert.com.ar`)

> **REGLA MANDATORIA DE MANTENIMIENTO:**
> Todo agente IA que realice cambios relevantes en este proyecto (arquitectura, dependencias, endpoints, base de datos, Docker, Cloudflare, n8n, SEO, diseño o flujos de deploy) **DEBE actualizar este archivo `AGENTS.md` antes de dar la tarea por terminada**. Mantener esta documentación al día es obligatorio para evitar regresiones y problemas futuros.
>
> **REGLA MANDATORIA DE INTERNACIONALIZACIÓN (i18n):**
> Todo texto visible de la UI **DEBE** pasar por el sistema de diccionarios tipados estilo Android en `site/src/jsMain/kotlin/ar/com/martinrevert/web/i18n/` (`AppStrings`). **NUNCA** hardcodear textos nuevos directamente en los composables. Ante cualquier creación, agregado o modificación de textos o idiomas, **TODOS los 8 idiomas oficiales (`es`, `en`, `de`, `fr`, `pt`, `it`, `zh`, `ja`) deben mantenerse sincronizados** (con fallback obligatorio a **`en`** para cualquier otro idioma del dispositivo).
>
> **REGLA MANDATORIA DE PRIVACIDAD (REPO PÚBLICO):**
> Este repositorio es **público**. **NUNCA** commitear contraseñas, API keys, tokens, IPs internas, IDs de webhooks privados, dumps SQL ni rutas locales con nombres de usuario. Toda configuración sensible debe inyectarse únicamente por variables de entorno en Portainer.

---

## 1. Visión General y Stack Tecnológico

Sitio web personal full-stack de **Martin Revert** (`https://martinrevert.com.ar`), diseñado con enfoque *dark-mode first*, glassmorphism CSS nativo, Bento Grid, CV interactivo, blog dinámico multilingüe con CMS WYSIWYG y asistente IA propio (**Robotito**).

* **Framework:** Kobweb `0.25.1` (Kotlin Multiplatform `2.4.10`, Compose HTML / Silk, modo Full-Stack `includeServer = true` con Ktor embebido).
* **Build Tool:** Gradle `9.6.1` (con `kotlinx.serialization`).
* **Runtime Producción:** Docker sobre **`eclipse-temurin:25-jre-alpine`** (Java 25 LTS, arquitectura nativa **`linux/arm64`**), gestionado vía **Portainer GitOps**.
* **Base de Datos:** **MariaDB** (`mariadb:latest`), pool **HikariCP** + driver `org.mariadb.jdbc:mariadb-java-client`. Tablas: `blog_posts`, `blog_post_translations`, `blog_comments` (`ON DELETE CASCADE`, visibilidad `visible` moderable desde `/admin`), `home_configs` (`DRAFT` / `PUBLISHED` / `ARCHIVE`, con siembra automática del diseño inicial) y `home_config_translations` (`ON DELETE CASCADE`).
* **Home CMS (`/api/home` + `HomeRenderer.kt` + `HomeCmsEditor.kt` + `Layout.kt`):** Administración completa de la página principal y del chrome global del sitio en `/admin` (pestaña **Página Principal**, separada de **Blog y Comentarios**). Permite editar la **Navbar** (visibilidad, sticky, logo, selector de idioma, botón Día/Noche y links ordenables/estilizables), el **Footer** (visibilidad, layout centrado/fila, título, tagline, copyright y links ordenables), encender/apagar y reordenar secciones (`HERO`, `BENTO_GRID`, `CV`, `CONTACT`), agregar/duplicar/quitar/reordenar cards del Bento Grid (`TEXT`, `METRIC`, `LINKS`, `LIST`, `RICH_HTML`, `BLOG_RECENT`, `ROBOTITO_CHAT`), cambiar su tamaño (`col-span-3..12`, `row-span-1..2`), editar el CV completo (experiencia, educación, skills) e invertir/dimensionar Contacto y Robotito. Soporta flujo **Borrador → Vista Previa (8 idiomas, Desktop/Móvil, incluyendo Navbar y Footer) → Publicar (sin traducir) / Publicar y Traducir** e historial con rollback, con indicadores de progreso (`.btn-spinner`) en todos los botones de `/admin`. `publish_only` sincroniza automáticamente los cambios de layout/orden/tamaño sobre las traducciones existentes sin llamar a n8n; `publish` y `retranslate` corren de forma asíncrona (`HomeTranslationManager`, sin timeout de Cloudflare) y usan **traducción diferencial (`translateDelta`)** con claves estables por `id` enviando a n8n solo los campos de texto modificados. El Home público (`Index.kt`) y `PageLayout` inicializan con fallback en memoria + caché local (`mr_home_cache_<lang>`) para evitar saltos de layout (`CLS = 0.000`).
* **Comentarios y Anti-Spam (`/api/comments`):** Sistema multicapa sin scripts externos (`CommentAntiSpam.kt`): campo honeypot (`website`), reto matemático firmado con HMAC-SHA256 + tiempo mínimo de envío (1.5s) y expiración (1h), rate limit por IP (`SHA-256` hash) y validación de enlaces/contenido. La visibilidad (`visible`) y eliminación se gestionan desde `/admin`.
* **Asistente IA (`Robotito`):** Workflow de **n8n** con `AI Agent` + OpenRouter + memoria de sesión, consumido internamente vía proxy `/api/chat` (`N8N_CHAT_WEBHOOK_URL`).
* **Traductor IA del Blog y Home:** Workflow de **n8n** con `openrouter/free`, consumido internamente vía `N8N_TRANSLATE_WEBHOOK_URL` al guardar o editar artículos (`PostTranslator.kt`), y vía `N8N_HOME_TRANSLATE_WEBHOOK_URL` (con fallback automático a `N8N_TRANSLATE_WEBHOOK_URL`) para traducir el 100% de los textos de la página principal (`HomeTranslator.kt`), con ajuste manual por idioma en `/admin`.
* **Editor WYSIWYG (`/admin`):** **Quill 2** (`quill@2.0.3`, licencia MIT) cargado de forma **lazy solo dentro de `/admin`** (`loadQuillAndInit` en `Admin.kt`) para no penalizar el rendimiento/PageSpeed de la landing y el blog. No agregar Font Awesome ni librerías CSS globales innecesarias en `<head>`.
* **Analytics:** **Google Analytics 4 (`G-908FHNE0CR`)** cargado directamente vía `site/src/jsMain/resources/public/gtm.js` (script externo para evitar problemas SAX XML con `&` en `build.gradle.kts`), excluyendo automáticamente `/admin` y enviando `page_view` en navegación SPA.
* **Edge y Seguridad (Cloudflare):**
  * Cloudflare Tunnel hacia el contenedor en puerto 80 (sin exponer puertos en el router).
  * SSL/TLS `Full (Strict)`, TLS mínimo `1.2`, Always Use HTTPS, HSTS (`nosniff: true`).
  * **Cloudflare Access** protegiendo `/admin`.
  * **Cache Rules:** bypass en `/api/*` y `/admin*`; TTL de 30 días (`2592000s`) en `/web.js`, `/styles.css`, `/gtm.js` y `/favicon.ico` (purgar caché en Cloudflare al desplegar cambios en assets).
  * **SEO & AI Crawlers:** `ai_bots_protection: disabled` para permitir indexación junto con `/robots.txt`, `/llms.txt`, `/.well-known/ard.json` + `/.well-known/ai-catalog.json` (Agentic Resource Discovery), `/api/sitemap` y JSON-LD (`Person`, `WebSite`, `BlogPosting`).

---

## 2. Internacionalización (i18n) — UI y Blog Dinámico

* **Idiomas soportados (8):** Español (`es`), Inglés (`en`, **fallback por defecto**), Alemán (`de`), Francés (`fr`), Portugués (`pt`), Italiano (`it`), Chino (`zh`) y Japonés (`ja`).
* **Detección automática:** `detectDeviceLang()` lee `window.navigator.languages` / `window.navigator.language` del dispositivo cliente y hace fallback a `en` para cualquier otro idioma. El visitante también puede cambiar el idioma desde el selector en la barra superior (`localStorage` clave `mr_lang`).
* **Diccionarios estilo Android:** `I18n.kt` define el contrato `data class AppStrings(...)` y existen 8 archivos dedicados (`StringsEn.kt`, `StringsEs.kt`, `StringsDe.kt`, `StringsFr.kt`, `StringsPt.kt`, `StringsIt.kt`, `StringsZh.kt`, `StringsJa.kt`). El compilador de Kotlin garantiza que ninguna clave falte en ninguno de los 8 idiomas.
* **Traducción automática de posts:** Al crear/editar un post (`POST /api/posts` o `PUT /api/posts?id=...`), `PostTranslator.kt` llama a `N8N_TRANSLATE_WEBHOOK_URL` y `BlogDatabase.saveTranslations()` persiste las 8 versiones en `blog_post_translations` (`ON DELETE CASCADE`). También existe `POST /api/posts?action=retranslate&id=<id>` para re-traducir posts existentes.

---

## 3. Qué HACER y Qué NO HACER (Antirregresiones)

### ✅ QUÉ HACER
1. **Mantener `-Xmx3g` en `gradle.properties`:** tanto `org.gradle.jvmargs=-Xmx3g` como `kotlin.daemon.jvmargs=-Xmx3g` son necesarios para que `:site:compileDevelopmentExecutableKotlinJs` no falle por `OutOfMemoryError`.
2. **Forzar `HTTP/1.1` en clientes Java `HttpClient` (`Chat.kt`, `PostTranslator.kt`, `HomeTranslator.kt`):** usar `.version(HttpClient.Version.HTTP_1_1)` al hablar con n8n (Node.js/Express se cuelga en `POST` si recibe `Upgrade: h2c`).
3. **Mantener `server.cors.hosts` en `site/.kobweb/conf.yaml`:** incluir `martinrevert.com.ar` y `www.martinrevert.com.ar` con `https` y `http` para evitar `403 Forbidden` en `POST`/`PUT`/`DELETE` detrás de Cloudflare Tunnel.
4. **Compartir la red Docker externa `n8n_n8n_network`:** permite que `martinrevert-web` resuelva `mariadb` y `n8n` por DNS interno sin hairpin NAT ni IPs fijas.
5. **Purgar la caché de Cloudflare** tras deploys con cambios en `/web.js`, `/styles.css`, `/gtm.js` o `/favicon.ico` (tienen TTL de 30 días en Edge y Browser).
6. **Respetar diseño y UX:** modo noche por defecto, glassmorphism CSS nativo (`backdrop-filter`, no Haze 2.1 que es Canvas/Skia), chat de Robotito embebido en `#contacto` (no botón flotante).
7. **Exponer estado global de Compose HTML vía `CompositionLocal<MutableState<T>>` (`LocalAppLangState`):** no depender de `mutableStateOf` dentro de un `object` ni de callbacks en `DisposableEffect` para refrescar páginas en vivo; mutar directamente `var currentLang by LocalAppLangState.current` (mismo patrón que `ColorMode.currentState`).
8. **Cargar Google Fonts con `display=optional` y `media="print"` → `onload="this.media='all'"` en `gtm.js`:** evita bloqueo de render y garantiza `CLS = 0.000` en 4G móvil (con `display=swap`, el cambio tardío de `Space Grotesk` dispara `CLS > 0.20`).
9. **Usar JaCoCo (`0.8.14`) para cobertura JVM y mantener los gates bloqueantes:** ejecutar `./gradlew :site:jvmTest :site:jvmTestCoverageReport :site:jvmTestCoverageVerification :site:jsTest` antes de pushear (no usar Kover `0.9.1`, incompatible con Kotlin `2.4.10`).
10. **Verificar URLs externas y manifiestos SEO/ARD antes de commitear:** comprobar que los perfiles externos resuelvan al perfil real vía HTTP/API (ej. Stack Overflow `876001/martin-revert`), que `robots.txt` no tenga directivas no estándar (`Agentmap:`) y que `ard.json` / `ai-catalog.json` incluyan `text/markdown; profile="urn:air:agent-skills"` para `llms.txt`.
11. **Renderizar SVG de marca inline en Compose HTML cuando deba adaptarse al tema Día/Noche:** usar `TagElement` con `document.createElementNS("http://www.w3.org/2000/svg", ...)` y `currentColor` / `var(--accent-primary)` (como `HorizontalBrandLogo()` en `Layout.kt`). Los `.svg` en `site/src/jsMain/resources/public/` se sirven en `/`, y Kobweb ya inyecta `/favicon.ico` automáticamente (el favicon vectorial adicional `/logo.svg` se declara en `site/build.gradle.kts`).
12. **Verificar purga de caché en Cloudflare tras el deploy:** el token de Cloudflare requiere el permiso `Zone → Cache Purge → Purge`; luego confirmar por HTTP que `/favicon.ico`, `/web.js` o `/styles.css` devuelvan `CF-Cache-Status: MISS` y el tamaño actualizado en bytes.

### ❌ QUÉ NO HACER
1. **NO usar `.kobweb/server/start.sh` en el `Dockerfile`:** mantener `ENTRYPOINT ["java", ..., "-jar", ".kobweb/server/server.jar"]` para compatibilidad con Alpine Linux.
2. **NO poner `&` sin escapar dentro de `unsafe { ... }` en `site/build.gradle.kts`:** `kobwebGenSiteIndex` parsea `<head>` como XML estricto (SAX).
3. **NO exponer n8n ni MariaDB a internet:** el acceso del sitio debe ser siempre interno vía `/api/*`.
4. **NO hardcodear secretos, IPs privadas ni credenciales en el código o `docker-compose.yml`:** inyectar siempre vía variables de entorno del Stack de Portainer (`DB_HOST`, `DB_PORT`, `DB_NAME`, `DB_USER`, `DB_PASSWORD`, `N8N_CHAT_WEBHOOK_URL`, `N8N_TRANSLATE_WEBHOOK_URL`).
5. **NO inventar historial laboral/educación en `CvData.kt`** sin datos reales del usuario.
6. **NO usar `<img src="...svg">` para logos con colores oscuros fijos (ej. `#0F172A`) sobre el tema oscuro ni `document.createElement` para nodos SVG:** `<img>` aísla el SVG e impide heredar `currentColor`/CSS variables, y `createElement` sin namespace SVG genera `HTMLUnknownElement` que no se renderiza.

---

## 4. Flujo de Build y Deploy (GitHub Actions + GHCR + Portainer GitOps)

El despliegue a producción se dispara automáticamente al pushear a la rama **`master`**:

1. **GitHub Actions (`.github/workflows/deploy.yml`):**
   * **Tests unitarios y Gate de Coverage (`./gradlew :site:jvmTest :site:jvmTestCoverageReport :site:jvmTestCoverageVerification :site:jsTest`):** ejecuta tests en `commonTest`, `jvmTest` (con H2 en modo MariaDB en memoria + servidores HTTP locales stub para probar `BlogDatabase`, `PostTranslator`, `Posts`, `Post`, `Chat`, `Sitemap`, `Hello` y validación de assets públicos SEO/ARD) y `jsTest` (validación completa de los 8 diccionarios i18n y `CvData`). JaCoCo bloquea el deploy si la cobertura JVM cae debajo de **90% líneas** o **78% ramas** (reporte HTML/XML subido como artefacto `jacoco-coverage-report`).
   * Exporta Kobweb full-stack (`kobweb export --layout fullstack --notty`) con JDK 25.
   * **Gate bloqueante de Lighthouse (`scripts/lighthouse-gate.mjs`):** levanta el servidor de producción exportado en `http://127.0.0.1:8080` contra un contenedor efímero de `mariadb:latest`, ejecuta **3 corridas por perfil** (**Escritorio** y **Móvil**) tomando la **mediana** para evitar ruido de CPU en runners compartidos, publica la tabla en el *Job Summary*, sube los reportes HTML/JSON como artefactos (`lighthouse-reports`) y **bloquea el deploy** si cae por debajo de los umbrales mínimos (`Accessibility 100`, `Best Practices 100`, `SEO 100`, `Agentic 100`, `CLS <= 0.05`, `Performance Desktop >= 80` / `Mobile >= 45`). También corre en Pull Requests hacia `master` sin publicar imagen.
   * Solo si Lighthouse aprueba (y no es PR), construye la imagen **`linux/arm64`** (`eclipse-temurin:25-jre-alpine`) y la publica en **`ghcr.io/martinrevert/web:<sha>`** y `:latest`.
   * Actualiza la etiqueta `image:` en `docker-compose.yml` con `[skip ci]` para evitar race conditions.
2. **Portainer GitOps (`martinrevert-web` Stack sobre `refs/heads/master`):**
   * Detecta el cambio en `docker-compose.yml`, descarga la imagen nueva (`ForcePullImage: true`) y recrea el contenedor automáticamente.
   * Las variables de entorno sensibles viven únicamente en la configuración del Stack en Portainer.
