# Repository checks

Some historical reports below refer to the history before the current root
commit (`927249bb`, followed by `212bcdab` on `master`). Those commits are not in
`master`; they are kept only in the private backup taken before the rewrite.
CI run IDs, artifact IDs and dated branch names are not commit SHAs.
Historical artifacts may expire; their recorded identifiers do not guarantee availability.

The current application identity and license are documented in the repository's
`README.md`, `LICENSE.md`, `NOTICE.md` and `docs/BRAND_STANDARD.md`.
`SOURCE_INVENTORY.tsv` covers the files tracked in this tree. Its classifications
record the existing inventory and do not establish exclusive authorship.

## Current verification

The current CI definition is `.github/workflows/ci.yml`. It checks the source
inventory, unit tests, debug and minified release builds, lint, Room schemas and
APK contents. Use the successful run for the exact source SHA being reviewed.
Generated APK licenses are compared with the canonical root license files.
Physical validation is deferred by the owner; CI does not establish device performance.

## Revisión de la rama de mantenimiento · 2026-12-16

Base de comparación: [`v3.1.7 @ d5bcc70`](https://github.com/ReinierTutoriales/VireoLumaTV-browser/releases/tag/v3.1.7).
La revisión inicial de `4cdce66` abarcó 24 commits y 113 archivos. El árbol final
de la rama (`ee990d5`, 114 archivos respecto a la base) coincide con el integrado
por squash en [`master @ 5ee8474`](https://github.com/ReinierTutoriales/VireoLumaTV-browser/commit/5ee84740f1aa28fd2d11c653f9ad81b3a953dc46).
La [CI de ese SHA integrado](https://github.com/ReinierTutoriales/VireoLumaTV-browser/actions/runs/49882850411)
aprobó build, arranque en API 24/28/34/37 y `ci-gate`. Esa evidencia no
corresponde a una nueva publicación: la versión pública sigue siendo 3.1.7, código 141.

### Evidencia de CI

- El [intento 2](https://github.com/ReinierTutoriales/VireoLumaTV-browser/actions/runs/49859527644/attempts/2) quedó en **6/6 trabajos aprobados**: compilación y lint, arranque en API **24, 28, 34 y 37**, y `ci-gate`.
- Los XML del [artefacto de pruebas](https://github.com/ReinierTutoriales/VireoLumaTV-browser/actions/runs/49859527644/artifacts/17028989789) suman **707 pruebas Android/JVM** sin fallos, errores ni omitidas. El registro de build también muestra **23 pruebas Rust** y **14 casos del control de publicación**.
- En el primer intento, el [emulador API 34](https://github.com/ReinierTutoriales/VireoLumaTV-browser/actions/runs/49859527644/job/153655580098) devolvió `fork failed: Out of memory` en `dumpsys webviewupdate`, antes de instalar el APK. El [reintento de API 34](https://github.com/ReinierTutoriales/VireoLumaTV-browser/actions/runs/49859527644/job/153660608353) ejecutó arranque, navegación con D-pad y el retorno de incógnito; no hubo cambio de código entre intentos. Un reintento verde no demuestra que el problema del emulador no pueda repetirse.
- Los cuatro [XML de lint del build](https://github.com/ReinierTutoriales/VireoLumaTV-browser/actions/runs/49859527644/artifacts/17028884892) muestran **9 avisos y 0 errores por variante**. Ya no aparecen los avisos de AndroidX Core obsoleto ni de acceso de producción anotado como solo para pruebas. Los avisos restantes no se han ocultado: idiomas de App Bundle, Wi-Fi/Leanback, ABI para ChromeOS, HTTP de compatibilidad, carga de prueba de JNI, dos recursos sin usar, icono monocromático y constructor de una vista.
- La CI verifica APK de las tres ABI en debug y release minificada y prueba el arranque en emulador x86_64. La base de la [prueba de actualización](../../.github/workflows/ci.yml) es **v2.0.16**, con firma de laboratorio: no prueba la instalación encima de la v3.1.7 pública con la llave de distribución.

### Contratos revisados y cómo verificar cambios

| Área | Comportamiento confirmado en la rama | Evidencia concreta o límite |
| --- | --- | --- |
| Mando, pestañas y Ajustes | Los metadatos de la página activa no cambian la selección del mando. Ajustes muestra una sola página enfocable y no vuelve a escribir opciones idénticas. | `BrowserNavigationTest`, `SettingsTabsTest`, `SettingsModelTest` y [flujo D-pad](../../scripts/test-native-home-navigation.py); no prueba la latencia de entrada ni todos los mandos. |
| Red | WebView conserva el transporte de las páginas. Un cambio de red utilizable puede recuperar una página que falló; no se vuelve a cargar toda pestaña. Favoritos solo lee favicons guardados. | `NetworkWatcherTest`, `BrowserNavigationTest`, [app y reglas de red](../REGRESSION_POLICY.md); mediciones de tráfico y estabilidad Wi-Fi/Ethernet en TV pendientes. |
| Descargas e historial | Reiniciar una descarga HTTP 200 truncada no repone el contador de intentos; solo el avance de un 206 validado lo hace. El historial persistido se limita a 8 MiB. | `DownloadTransferTest`, [diseño de una WebView principal](../SINGLE_LIVE_TAB.md); el límite posterior a serializar no limita por sí solo la asignación transitoria. |
| Bloqueador | La caché principal, la de popups y el marcador vacío solo se combinan si sus generaciones coinciden. El último conjunto coherente sigue activo si falla la preparación del nuevo; el texto completo permite recuperar el conjunto sin red. El adapter mantiene la parte `document` de las listas mixtas. | `AdblockUpdateTest` cubre ambos órdenes de cachés desfasadas, marcador obsoleto, fallo de preparación y 304 posterior; [alcance del motor y fuentes](../ADBLOCK_AUDIT.md). El caso de réplicas se documenta abajo. |
| TLS, privacidad y actualizador | Se cancela TLS inválido y el aviso local no permite continuar. El modo privado arranca separado y vuelve al normal. El APK se verifica y se vuelve a comprobar al regresar del permiso de instalación. | `CertificateWarningPageTest`, `SettingsTabsTest`, [guion de incógnito](../../scripts/test-private-startup.py) y [evidencia de privacidad](../PRIVACY_POLICY_EVIDENCE.md). HTTP explícito sigue permitido para sitios antiguos o locales. |
| Dependencias, licencias y APK | AndroidX Core 1.20.0 está fijado; AndroidX WebKit 1.18.0 no determina la versión de System WebView de la TV. CI comprueba catálogos de listas y avisos Rust; adblock-rust 0.13.11 conserva los adaptadores locales todavía necesarios. | [Catálogo](../../gradle/libs.versions.toml), [POM de Google Maven](https://dl.google.com/dl/android/maven2/androidx/core/core/1.20.0/core-1.20.0.pom), `Cargo.lock` e informes de procedencia. No se presume una ejecución separada de RustSec. |
| Publicación | Un fallo al consultar GitHub detiene el flujo. El tag nuevo se fija al SHA verificado antes de crear la release; no se fuerza un tag ni se reemplazan archivos. | [14 comprobaciones de lógica](../../scripts/test-release-target.sh) sin publicar; la protección de tags en GitHub y una ejecución firmada de publicación son comprobaciones distintas. |
| Fluidez y memoria | El benchmark falla si no hay resultados y conserva P95/P99 cuando están disponibles. No hay una medición de rendimiento del SHA revisado que permita atribuir velocidades o ahorro. | [Métricas oficiales](https://developer.android.com/topic/performance/benchmarking/macrobenchmark-metrics). Comparar en el equipo TV de referencia, el mismo System WebView y la misma red: D-pad hasta respuesta visible, arranque y PSS de app y renderer. |

### Seguimiento: el orden de las réplicas ya no decide el reintento

En el código revisado originalmente solo se conservaba la última excepción.
La corrección distingue un intento de transporte puro de uno que también
recibió una respuesta HTTP inválida o un error de TLS. El reintento inmediato
al recuperar red solo se permite si no se validó ninguna lista y todos los
fallos fueron de transporte. Un HTTP 503 combinado con una conexión rechazada
conserva la espera en ambos órdenes; las reglas guardadas no se descartan.

Los dos órdenes están cubiertos en
[`AdblockUpdateTest`](../../app/src/test/java/com/reiniertutoriales/vireolumatv/activity/main/AdblockUpdateTest.kt);
[`AdblockListDownloaderTest`](../../app/src/test/java/com/reiniertutoriales/vireolumatv/adblock/AdblockListDownloaderTest.kt)
comprueba también TLS con una excepción de socket encadenada. El run histórico
de `4cdce66` es anterior a este ajuste. El [reintento del SHA de rama](https://github.com/ReinierTutoriales/VireoLumaTV-browser/actions/runs/49870152577)
y la CI de `5ee8474` aprobaron sus seis trabajos.

### Contraste posterior a la integración

- Quick fixes se comprueba antes de leer las otras listas. Si el contenido coincide
  con el conjunto principal y de popups verificado en el proceso actual, no se
  leen ni recompilan las otras listas. Tras un arranque, o si cambian las reglas
  (incluidas las sublistas), se exige reconstruir el conjunto para adoptar el cambio.
  El chequeo rápido fallido conserva su propio plazo de reintento; la actualización
  completa mantiene su calendario. Véase `AdblockUpdateTest`.
- El interruptor de Ajustes aplica el bloqueo en el momento. El aviso de recarga
  aparece al cerrar Ajustes solo si el valor final difiere del inicial y la pestaña
  visible hereda el ajuste. `MainSettingsLifecycleTest` cubre un cambio neto y dos
  cambios que se anulan.
- Volver en el aviso TLS usa el historial cuando lo hay o sustituye el aviso por
  Inicio local. El [test del botón](../../scripts/test-home-page-security.cjs)
  ejecuta ambas ramas del manejador; no simula Chromium ni el mando de una TV.
  El certificado sigue rechazado y la página no incorpora un puente.

## Revisión del 10 de noviembre de 2026 (PR #264)

Base: `master` `1bfae18`; PR original `2b1af14`. La revisión añade comprobaciones de
integración y entradas adversariales; no cambia motor, datos, versión ni firma.

- Cápsula: los márgenes XML se sumaban a los de Compose. La captura anterior no
  enlazaba las acciones y podía pasar sin dibujar controles. Las capturas ahora
  exigen controles y pestañas visibles, sin solapamiento, y márgenes relativos a
  la ventana. Se conserva la comprobación con texto ampliado.
- Ventana compacta: la fila de comandos permite desplazarse y recuperar mediante
  D-pad el último comando sin reducir su objetivo táctil.
- Pestañas: el máximo incluye título y cierre y se calcula desde la ventana para
  que quepan cuatro pestañas y «+» (198 dp en 960 dp). Pestañas, cierre y «+»
  usan la altura de los comandos (40 dp en TV, 48 dp táctil); Google no fija un
  ancho de pestaña de navegador TV. El cierre comparte centro vertical con el
  título y tiene espaciado interior simétrico. Se omite el borde en reposo:
  `border(0.dp)` dibujaba una línea de un píxel. La captura previa medía 284 px
  para la pestaña larga en el lienzo mdpi de 960 px y mostraba ese borde interior.
- Sugerencias: la lista se desplaza dentro de su altura disponible; seis resultados
  de dos líneas con texto al 150 % conservan el acceso con D-pad y puntero. La
  [prueba de reproducción](https://github.com/ReinierTutoriales/VireoLumaTV-browser/actions/runs/42917807057)
  falló al intentar alcanzar el sexto resultado; las otras 601 pruebas pasaron.
- Selector: el resultado conserva su propietario; una segunda solicitud no lo
  sustituye y navegar o destruir la página cancela su callback una vez. Sólo
  acepta URI de contenido de proveedores externos; rechaza rutas directas y
  proveedores del propio UID, también en selecciones múltiples.
- Descargas: Referer elimina credenciales y fragmento, se limita al origen para
  otro origen y se omite de HTTPS a HTTP, también tras redirecciones. Se aplica
  un valor seguro predeterminado; no se conoce la Referrer-Policy de la página.
- Blob: la admisión limita peticiones pendientes por página y por proceso, tanto
  en el trabajador como en las respuestas al hilo principal. Las pruebas incluyen
  saturación, recuperación, cancelación y entrega de una transferencia completa.

La [ejecución de reproducción](https://github.com/ReinierTutoriales/VireoLumaTV-browser/actions/runs/42915590028)
detectó los márgenes duplicados, capturas sin controles, Referer y cola sin límite.
El parser de resultados del selector requiere un sustituto de plataforma en
Robolectric: esas pruebas no ejecutan el proveedor Chromium real.
Los resultados finales se registran en el PR para su SHA exacto; una reproducción
fallida no acredita la corrección. Mando, vídeo, proveedor WebView y rendimiento
en una TV física siguen pendientes. No se ha publicado una versión por esta revisión.

Fuentes: [entrada TV](https://developer.android.com/training/tv/get-started/controllers),
[layouts TV](https://developer.android.com/design/ui/tv/guides/styles/layouts),
[pestañas TV](https://developer.android.com/design/ui/tv/guides/components/tabs),
[bordes Compose](https://developer.android.com/reference/kotlin/androidx/compose/foundation/border.modifier),
[selector WebView](https://developer.android.com/reference/android/webkit/WebChromeClient#onShowFileChooser(android.webkit.WebView,%20android.webkit.ValueCallback%3Candroid.net.Uri[]%3E,%20android.webkit.WebChromeClient.FileChooserParams)),
[Referer HTTP](https://www.rfc-editor.org/rfc/rfc9110.html#section-10.1.3).

## Historical source migration record

Closed on 2026-11-01 at `66459a60`, measured with
`python3 scripts/measure-inherited-lines.py --rev 66459a60`: 878 of 14 310 counted
lines in `app/src/main` are still attributed by `git blame -w -C` to commits made
before this project. Breakdown: layouts 362, Kotlin 309, manifest and other XML 133,
values 56, HTML 18, JavaScript 0.

Those lines are the forms the Android platform requires (`super.onCreate`,
`setContentView`, Room annotations, `<intent-filter>`, `android:exported`,
`layout_width`, document boilerplate). They carry no upstream design, text or
identity. Upstream translations, names, credits, notices, data layout and the
pointer, tab, download, history and database designs have been replaced.
Rewriting the remaining lines would only alter `git blame`, so it is not pursued.

## Device and regression evidence

Dated reports describe their own recorded builds. Preserve measurements and traces;
compare their source SHA and conditions before using them as a baseline.

- [Android TV and low-memory audit](ANDROID_TV_LOW_RESOURCE_AUDIT_20261007.md)
- [Restore and User-Agent fixes](OFF_DEVICE_FIXES_20261007.md)
- [Filter update checks](ADBLOCK_OFF_DEVICE_20261007.md)
- [TV interface checks](TV_UI_REFRESH_20261007.md)
- [Regression policy](../REGRESSION_POLICY.md)
- [Roadmap](../ROADMAP.md)

Obsolete identity and migration reports are retained in Git history and the
repository backups, rather than presented as current project instructions.

## Interface icon sources (2026-11-03)

The current interface symbols come from the pinned Material Symbols Rounded
snapshot in `NOTICE.md`, converted from SVG paths to Android VectorDrawable.
The resource comments identify each upstream symbol; the inventory marks these
adapted resources as MODIFICADO. This is an
asset import under Apache 2.0, not a claim of independent icon authorship.
No icon library, icon font or network font loader is added.
