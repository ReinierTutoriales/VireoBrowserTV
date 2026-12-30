# Política de estabilidad, navegación y modernización

Vigente desde 2026-10-07. Objetivo: mejorar el navegador TV preservando sus
recorridos críticos y detectar fallos antes de entregar versiones. No existe
una garantía técnica de cero regresiones; esta política exige pruebas y
mediciones adecuadas al riesgo. Aplica a colaboradores y agentes mediante
`AGENTS.md`, al trabajo mediante `ROADMAP.md` y a revisión mediante la plantilla PR.

El [plan detallado de ejecución](IMPLEMENTATION_PLAN.md) concreta tareas,
recorridos, mediciones y aceptación; mantiene separado lo propuesto de lo entregado.

## 1. Estado actual y restricciones reales

Base de esta política: `660c0db`. Las pruebas actuales cubren partes del
contrato, pero no toda la aplicación con WebView real. CI construye debug/release,
ejecuta pruebas Android/Javascript y controla el esquema Room; no ejecuta
actualmente la matriz completa en una TV física ni benchmarks de release.
La plantilla PR y AGENTS son reglas de trabajo: **no configuran por sí solos
protección de rama ni impiden un merge en GitHub**. No se ha modificado esa
configuración administrativa.

El repositorio usa WebView del sistema con AndroidX WebKit. La biblioteca
`androidx.webkit:webkit:1.18.0` coincide con la estable consultada el
30 de octubre de 2026 [O4]. Actualizarla no sustituye el proveedor Blink
instalado por Android/OEM, ni garantiza soporte de todas sus funciones.

Hay una WebView viva por política de recursos; otras pestañas guardan estado y
se reconstruyen al seleccionarlas. Es una implementación deliberada, no prueba
por sí misma de un motor defectuoso. Puede causar recargas o perder estado que
WebView no serializa; debe verificarse la restauración y nunca aceptar pantalla
vacía como efecto permitido de ahorro.

El bloqueador conserva reglas funcionales si falla la red, distingue resultados
UPDATED/PARTIAL/CACHED/ERROR y programa actualización cada 24 horas,
reintento parcial a las 6 horas y reintento de fallo de red a los 60 minutos. Los disparadores de primer plano, sesión larga y conectividad se implementaron
en el [lote adblock](audit/ADBLOCK_OFF_DEVICE_20261007.md); validar integración
y compatibilidad real en TV sigue pendiente.
No concluir que cada resultado CACHED significa fallo del bloqueador. Solo un
intento sin listas validadas y con todos sus fallos de transporte puede adelantar
el reintento al recuperar red. Una respuesta HTTP rechazada, un fallo TLS o una
lista inválida mantienen la espera, independientemente del orden de las réplicas.
Al cambiar de red predeterminada, solo se reintenta la página visible si su carga
había fallado.
Abrir Favoritos usa iconos almacenados, sin contactar con los sitios solo para
cargar la lista.

## 2. Contrato de navegación protegido

**Correcciones solicitadas en TV (2026-10-29):** la cápsula recorre horizontalmente
los controles habilitados, incluida la dirección; OK activa su edición. Cada pestaña
añade un botón de cierre alcanzable con mando. Favoritos se retira del menú y de
las sugerencias sin borrar su tabla ni los datos guardados. Las ventanas de páginas
requieren una activación nativa consumible salvo excepción explícita del sitio.
Estas correcciones requieren CI y validación física; no resuelven por sí solas
los sistemas antiadblock de los reproductores.


**Cambio de contrato (2026-10-27, petición del propietario):** la barra inferior flotante se sustituye por una
cápsula superior única con URL, Atrás, Adelante, Recargar, Inicio, escudo del bloqueador y menú. Cerrar pestaña
sigue disponible en el menú y también mediante la X de cada pestaña. Pulsación larga en el escudo abre el detalle del bloqueador. Los recorridos
N01–N06 se leen con esta cápsula; el resto de comportamiento no cambia. Pendiente de validación en Android TV.

**Búsqueda por voz eliminada (2026-10-27, petición del propietario):** no hay entrada de menú, atajo ni
callback. El permiso `RECORD_AUDIO` se conserva para el micrófono que piden las páginas web.

**Puntero y mando (2026-10-27, petición del propietario):** el clic con OK sigue siendo un toque de dedo; el
scroll de borde, el modo agarrar y el desplazamiento del puntero se envían a la página como rueda y hover de ratón.
El stick analógico mueve el puntero a velocidad proporcional; el hat del gamepad es su D-pad. «Navegar con los ejes
del joystick» desactivado apaga solo el stick. Pendiente de validación en Android TV.
Al salir de un vídeo a pantalla completa la página recupera el modo que tenía antes (puntero o D-pad
directo); N05 no fuerza el puntero.

**Interfaz solo oscura (2026-10-27, petición del propietario):** el tema de la aplicación es oscuro siempre;
se retiran el ajuste Tema y la paleta clara. Los fondos de la app, Inicio y el aviso de certificado
son negros, con texto claro, foco diferenciado y fuente sans-serif del sistema;
Inicio no ofrece una variante clara. «Oscurecer las páginas web» depende solo de su ajuste
(activado por defecto), ya no del modo noche del sistema. Pendiente de validación en Android TV.

**Inicio nativo (revisión en curso, 2026-11-03; en Compose desde 2026-11-08):** búsqueda, tarjetas y edición se dibujan
en Compose; el documento interno vacío conserva el historial y las claves de localStorage existentes.
El acceso a ese almacén se verifica contra la URL interna exacta antes de ejecutar y al recibir la respuesta;
ningún sitio recibe un puente nuevo. Favoritos se conserva en ambos modos; localStorage sigue usando
el perfil WebView aislado de cada modo. El foco no abre el teclado:
OK o clic lo solicita; Arriba desde búsqueda abre la cápsula. Las miniaturas conservan el límite de 480 px.
En modo edición, OK sobre YouTube, un favorito o un acceso ofrece moverlo, editar su dirección (solo
accesos) o quitarlo; quitar un favorito lo borra también de Favoritos tras confirmar. El orden se guarda
en `vireo.home.order.v1` del mismo almacén (petición del propietario, 2026-11-03).
Sin nuevas dependencias. Requiere CI del conjunto y validación física de mando antes de integrar.

**Sugerencias de dirección (2026-10-27, petición del propietario):** al editar la dirección se muestran hasta
seis sugerencias locales del historial en lugar de la tira de pestañas.
La retirada de favoritos del 29 de octubre deja la lista vacía en incógnito; no
se consulta historial normal ni se borran datos existentes.
Abajo entra en la lista sin cancelar la edición, Arriba vuelve al campo, OK abre la sugerencia y Atrás sigue N04.
El campo ya no prohíbe las sugerencias del teclado (`textUri`) ni abre el teclado a pantalla completa.
Nada sale del dispositivo. Pendiente de validación en Android TV con varios teclados.

**Cierre y escudo (2026-10-30, petición del propietario):** la X tiene un objetivo de 48 dp;
Derecha desde el título la enfoca y la Izquierda vuelve al título. OK cierra esa pestaña;
en diseños RTL se invierten esas direcciones para seguir la posición visual del cierre.
la pulsación larga en título o cierre conserva las opciones. Al cerrar con la cápsula abierta,
esta permanece abierta; cerrar una pestaña de fondo conserva la página activa y un cierre
repetido de una pestaña retirada no actúa. El escudo es verde habilitado y rojo pausado,
con variantes contrastadas al enfocar; el detalle sigue indicando si hay reglas cargadas.
Validación física pendiente.

**Rediseño TV (2026-10-28, petición del propietario):** interfaz nativa de Android TV con vistas
AppCompat, sin dependencias nuevas. El foco invierte el control (superficie clara, contenido oscuro) y lo
escala 1,1 (botones), 1,05 (pestañas y botones de texto) o 1,025 (filas), según el sistema de foco de TV.
Los controles del navegador son una capa superior sobre un degradado, dentro de los márgenes seguros de
48/27 dp; las pestañas reparten el ancho entre los márgenes para que quepan cuatro y «+» (198 dp en 960 dp), con la altura y el objetivo de foco de los comandos (40 dp en TV, 48 dp táctil; 2026-11-10). El menú de aplicación es un panel
lateral a la derecha con icono por entrada; Atrás lo cierra sin elegir. La vista previa de otra pestaña
ocupa la pantalla detrás de los controles, sin recortar. Cambios de título o URL
en otra pestaña no cambian la selección del mando. Las acciones y el orden de foco
(N01–N06) conservan las correcciones posteriores de controles deshabilitados y cierre de pestañas. Pendiente de validación en Android TV.

**Escala de foco y tarjetas de Inicio (2026-12-26):** la migración a Compose (#236) borró los animadores de foco y
los controles dejaron de crecer. `tvFocusScale` recupera la escala del rediseño TV: 1,1 en botones, 1,05 en
pestañas y botones de texto y 1,025 en filas, en 120 ms. Al pulsar vuelven a su tamaño, como TV Material. Los colores
son los del estilo Google TV descrito abajo. Las tarjetas de Inicio
siguen los valores de `CardDefaults` de TV Material 1.1.0: contenedor `surfaceVariant` sin borde en reposo, borde
de 3 dp y escala 1,1 con foco, con 20 dp entre columnas. No usan el componente `Card` porque no responde a clics
de puntero. La escala solo afecta al dibujo: foco, clics y accesibilidad conservan los límites sin escalar, salvo
el título y la X, que crecen dentro de su pestaña, y la pista de los deslizadores, que responde donde se dibuja. Pendiente de validación física en Android TV.

**Estilo Google TV de los controles (petición del propietario, 2026-12-26):** sustituye la paleta de contornos de #227
y la regla del mismo día de no invertir los colores. En la auditoría sobre emulador, el foco se distinguía de sus vecinos
solo por un borde de 2 dp entre muchos otros bordes. Desde ahora:
- En reposo los controles son superficies tonales sin contorno. Con foco, el relleno es claro y el contenido oscuro,
  para que se vea a distancia. El puntero solo aclara el tono. Las tarjetas no se invierten: siguen oscuras, con borde
  de 3 dp, como `CardDefaults`. El campo donde se está escribiendo conserva fondo oscuro y borde, para ver el cursor.
- Botones, pestañas, dirección y búsqueda son píldoras o círculos; filas de 12 dp, tarjetas de 16 dp y paneles y
  diálogos con `corner_panel`. Los paneles usan `surface_container`; el fondo de pantalla sigue negro.
- Las filas en reposo son transparentes. Lo que se dibuje dentro de una fila toma su color de `LocalTvInverted`
  (`tvContentColor`, `tvSecondaryColor`); un color fijo claro desaparece sobre la fila con foco.
- El color cambia de una vez y solo se anima la escala, en su capa: `animateColorAsState` recomponía el control en cada
  fotograma. Cada pestaña es un composable propio para que mover el foco no recomponga toda la tira.
- Inicio usa tarjetas 16:9 (108 dp de alto mínimo) y la inicial del sitio si no hay icono guardado. Historial y
  Descargas muestran su título, porque nada en pantalla decía cuál de las dos estaba abierta.

**Coste de dibujo (2026-12-26):** comparadas en el mismo emulador y alternando versiones, el trabajo de interfaz por fotograma
bajó de 1,0 a 0,6 ms con el estilo nuevo; casi todo el tiempo restante es dibujar píxeles. Por eso Inicio no pinta un
fondo propio (la vista de la página está oculta y la ventana ya es negra) y el degradado de la cápsula se omite sobre
Inicio, donde solo oscurecía el título. Sobre páginas y vistas previas se mantiene.

**Pestaña recién abierta (2026-12-26):** se guarda cuando su página carga por primera vez. Antes solo se guardaba al cambiar
de pestaña o al pausar, y si el proceso moría en primer plano se perdía. Las pestañas privadas y los popups en
evaluación quedan fuera.

**Atrás en Android 16 (2026-12-26):** el sistema entrega la pulsación como DOWN, su propio callback y un UP cancelado.
`BackPresses` descartaba ese callback por duplicado si llegaba a menos de 150 ms del DOWN, y las pulsaciones cortas no
hacían nada: en el emulador de Google TV con API 36, 0, 60 y 120 ms no abrían la cápsula y 200 ms sí. El callback
completa ahora la pulsación en curso, una sola vez. La CI no lo detectaba:
en API 37 solo pulsa Atrás en diálogos, y sobre una página solo lo hace el benchmark, en API 34.

**Identidad de VireoBrowserTV (2026-12-23):** el nombre visible de la aplicación es **VireoBrowserTV** y sustituye a VireoLumaTV (2026-11-11). Por decisión del propietario, el `applicationId` (`com.reiniertutoriales.vireobrowsertv`), el repositorio, la dirección de actualización, las clases y los archivos `VireoBrowserTV-<versión>-<abi>.apk` usan también ese nombre; las claves de firma no cambian. Para Android es una aplicación nueva: una instalación de VireoLumaTV no se actualiza a esta y sus datos se quedan en la antigua. La prueba de arranque comprueba que la base de datos de la 2.0.16 se sigue migrando. El logotipo aprobado el 2026-12-23 (anillo con la V plegada y el play, que hace de inicial, las letras ireoBrowser y debajo TV en cuatro colores, dibujadas con trazo redondo) se genera con `scripts/generate-brand-assets.py`. El banner de TV es un vector opaco de 160 × 90 dp con fondo negro hasta los bordes para que el lanzador aplique una sola máscara; Acerca de conserva las esquinas transparentes. El icono adaptativo y el favicon usan el anillo con la V. El escudo conserva verde/rojo y las superficies AMOLED siguen negras.

**Interfaz en Compose (2026-11-08, plan integral del propietario):** Ajustes, Inicio, Favoritos, Historial,
Descargas, diálogos, sugerencias, menú del puntero, aviso y atajo de tecla se dibujan con Compose y TV
Material sobre ComponentActivity/ComponentDialog; ya no hay AppCompat, Fragment ni RecyclerView. Se
conservan los contratos anteriores: el foco no ejecuta acciones ni abre el teclado (OK edita los textos
en un diálogo o en el campo), Atrás cierra antes la selección o el diálogo, las pestañas de Ajustes solo
cambian al activarse y los textos se aplican al cerrar. El idioma usa LocaleManager en Android 13+ y,
antes, un valor propio que se aplica en cada contexto base, migrando una vez el registro de AppCompat.
Antes de cambiar idioma se guardan los textos pendientes. Las operaciones de Ajustes pertenecen al
ciclo de vida de su diálogo: cerrarlo cancela el trabajo pendiente y cierra la confirmación de
actualización. La fila de actualización conserva el foco e informa cuando está ocupada; las pestañas
se desplazan horizontalmente cuando no caben en el ancho disponible.
Con dos teclas de dirección el puntero no va más rápido en diagonal. Pendiente de validación en Android TV.

Estos recorridos deben seguir funcionando después de cada cambio que toque
MainActivity, ActionBar, pestañas, cursor, shortcuts o fullscreen.

| ID | Recorrido | Resultado obligatorio |
| --- | --- | --- |
| N01 | Página → abrir cápsula | Cápsula visible con foco en Atrás cuando está habilitado, o en el primer comando habilitado; foco accionable. |
| N02 | Mover foco por la cápsula → Abajo → pestañas → Arriba → URL | Controles alcanzables, sin ocultar filas por recibir foco; buscar no abre IME hasta activar edición. |
| N03 | Cápsula Atrás/Adelante/Recargar/Inicio | Ejecutar una sola acción sobre la pestaña seleccionada; botones coherentes con historial. |
| N04 | Editar dirección → Atrás/cancelar | Cerrar IME/edición antes de alterar historial; no enfocar accidentalmente Salir. |
| N05 | Vídeo fullscreen → Atrás/control de salida → navegador | Cerrar custom view una vez y mostrar la cápsula en esa misma pulsación; foco en Atrás accionable, acceso a pestañas y retorno al puntero, sin navegar otra URL. Si la página entra en fullscreen con la cápsula abierta, cerrarla para poder restaurar su foco al salir. Otra pulsación de Atrás en los 800 ms siguientes no cierra esa cápsula. |
| N06 | Pestaña A → preview B → comando de la cápsula | Aplicar al contenido seleccionado B, sin quedarse apuntando a A. |
| N07 | Diálogo/selector/permiso → cancelar o volver | Resolver callback una vez con su propietario; foco vuelve al lugar correcto. |
| N08 | Atrás desde raíz | Secuencia (2026-11-08, TV-DB): en la página Atrás abre la cápsula; si esa cápsula la abrió Atrás y la pestaña no tiene historial, el siguiente Atrás sale al launcher. Con historial, o con la cápsula abierta de otro modo (menú, Arriba), Atrás la cierra como antes. En Inicio (pantalla raíz de la app, 2026-11-10, petición del propietario) Atrás cierra antes la edición de accesos y luego sale al launcher, con o sin cápsula e historial; si la cápsula previsualiza otra pestaña, Atrás vuelve a Inicio. |
| N09 | Mando OK, D-pad, pulsación larga, gamepad y puntero | Un gesto físico produce una acción; se conserva selección, scroll y clic en enlaces. |
| N10 | Incógnito, cambio de modo, muerte/recreación de renderer | Mantener separación de datos y navegación recuperable sin abrir pestañas normales como privadas o viceversa. |

La auditoría F01 señala el bucle de Atrás del sistema. **No es una instrucción
para quitar el menú, los botones inferiores o hacer que Atrás navegue siempre**.
Antes del arreglo, definir estados y transición de salida; conservar N01–N10.
La recomendación oficial de TV exige foco comprensible y salida por Atrás [O2].

### Repaso general (2026-12-28)

**N06 en todos los comandos.** Con la pestaña B previsualizada, Atrás, Adelante, Recargar, Inicio y
la dirección escrita cerraban la cápsula primero y actuaban sobre A; Inicio y la dirección sustituían
la página de A. Cerrar pestaña del menú cerraba A, y lo elegido en Historial o Favoritos se abría en A.
Ahora abren antes la pestaña que muestra la tira (Cerrar pestaña cierra esa). Si su historial aún se lee
del disco, el comando espera: navegar antes lo descartaba. Atrás del mando, Abajo o un toque desde una
simple previsualización siguen devolviendo a A. Límite: Atrás y Adelante se habilitan según el historial
de A hasta que B se abre. Prueba: `BrowserNavigationTest`.

**Teclas del mando configuradas.** Las teclas asignadas a Atrás, Inicio y Recargar actuaban sobre A con B
previsualizada, y descartaban un historial que aún se leía. Siguen ya la misma regla que los botones de la
cápsula. Reproducir, pausar y avanzar siguen en la página abierta, que es la que suena. Prueba: `BrowserNavigationTest`.

**Ventana emergente mientras se previsualiza otra pestaña.** La tira guarda una posición, y cada pestaña
que se abría o cerraba la devolvía a A: si una ventana emergente aparecía o se bloqueaba con B previsualizada,
el siguiente comando iba a A. Ahora la tira busca la pestaña previsualizada y sigue en ella.
Prueba: `BrowserNavigationTest`.

**Diálogos de una página que no se ve.** Una ventana emergente aún en comprobación, o la página que la abrió,
podía mostrar un `alert`, `confirm` o `prompt` encima de la pestaña abierta, incluso con los diálogos bloqueados:
esa opción se consulta en la ventana de la página, que las ocultas no tienen. Ahora se cancelan.
Prueba: `BackgroundPageBlockingTest`.

**Ubicación preguntada dos veces.** La primera vez, tras permitir en el aviso del navegador y en el de Android,
el navegador volvía a preguntar: el diálogo de Android oculta la página, Chromium descarta su petición y la repite al
volver. Visto en el emulador con la 3.1.14. Ahora esa repetición, del mismo origen y en 5 segundos, se
responde con lo que el usuario acaba de contestar, una sola vez. Pruebas: `PagePermissionsTest` y `permissions_are_answered`.

**Resto del segundo plano (revisado, sin cambio).** Solo la pestaña abierta tiene ventana: al dejar de estarlo,
`WebViewPageEngine.detach` la retira, y su progreso, visitas y permisos no llegan a la interfaz. Las demás no
conservan WebView, salvo la que abrió una ventana emergente, que queda en pausa.

**Descargas sin tamaño conocido.** El menú de enlaces y las webs que no indican el tamaño crean la
descarga con 0 bytes, y 0 de 0 se leía como guardada: no se podía cancelar y, si el proceso moría,
no se marcaba como fallida. Ahora empieza con tamaño desconocido. Prueba: `DownloadStateTest`.

**Descargas de servidores lentos.** Si el servidor tardaba más de 10 segundos en empezar a responder, como al
preparar una exportación o un zip, la descarga cortaba, volvía a pedir el archivo y fallaba tras cinco intentos. No
había motivo anotado para ese límite. Ahora espera 60 segundos y cancelar cierra la conexión: antes se comprobaba al
terminar la lectura, y con el nuevo plazo habría tardado hasta un minuto. A cambio, un corte sin aviso a mitad de
descarga tarda más en detectarse y reanudarse. Pruebas: `DownloadBackoffCancellationTest` y `download_of_unknown_size`.

**Descargas con la pantalla detrás de otra aplicación.** La lista solo atendía a los avisos estando
delante, y cada aviso se da una vez: una descarga terminada mientras tanto seguía «en curso» y una
página leída en ese momento se perdía. Ahora los atiende hasta que se cierra.
Prueba: `DownloadsBehindAnotherAppTest`.

**Página que hace caer el motor web repetidamente (criterio del propietario).** Al morir el renderer,
la pestaña recargaba su dirección siempre: una página que lo cierra en cada carga entraba en un bucle sin
fin de CPU y memoria. La primera caída se recupera sola; si la siguiente llega antes de 60 segundos, no se
recarga y un aviso ofrece Reintentar o Volver a Inicio (Atrás equivale a Inicio). Inicio se abre en otra
pestaña, así la afectada conserva su dirección, sin cargar, junto a las demás.
Pruebas: `RendererRecoveryTest`, `BrowserNavigationTest` y el recorrido `renderer_death`, que mata el proceso real.

**Atrás sobre un vídeo en Android 16.** Cerraba el vídeo, pero no mostraba la cápsula ni las pestañas, como exige N05.
Desde Android 16 Atrás llega por el despachador del sistema, y WebView registra ahí su propia salida de pantalla
completa: el navegador creía que la había cerrado la página. Visto en el emulador (API 36), también con la 3.1.14, las
cuatro veces de cuatro. Mientras hay vídeo, el navegador registra ahora la suya con más prioridad.
Pruebas: `FullscreenBackTest` y el recorrido `fullscreen_video` en Android 16.

**Mando sin foco después de un clic de puntero.** Un ratón o un mando con puntero pone Android en modo táctil, en el que
los controles no toman el foco. Si la cápsula se abría entonces, la página de detrás lo conservaba y las flechas no
llegaban a ningún botón. Visto en el emulador (API 28 y 36). Ahora la primera pulsación de una flecha da el foco a la cápsula.
Prueba: el recorrido `the_remote_works_after_a_pointer`.

**Recorridos con el mando.** Las auditorías leían código y se les escapaban fallos de uso. La CI abre ahora el
APK minificado en un emulador (API 34), pulsa teclas reales y compara lo que pasa con lo que recibe un servidor
local: `scripts/test-remote-journeys.py`, 22 recorridos de pestañas, cápsula, Atrás, pantalla completa, descargas,
historial, favoritos, ajustes, incógnito, cierre del proceso, caída del motor web, permisos, DLNA y anuncio de la
TV para Cast. Con la 3.1.14, 8 de los 16 primeros fallaban por los fallos de esta sección. No sustituyen la prueba
en una TV física. Cada recorrido borra los datos de la aplicación: usarlo solo en emuladores desechables.
Varios se repiten en Android 9 y en la imagen Google TV de Android 16, donde cambian WebView, Atrás y el teclado.
Límite visto en Android 9: con WebView 69, también en la 3.1.14, un enlace con el atributo `download` no llega a pedir
el archivo; sin ese atributo la descarga funciona. No se ha averiguado qué versión lo corrige.
Las órdenes de Cast (`cast_orders_reach_only_their_tab`) quedan fuera de la CI: YouTube responde 403 a la sesión
abierta desde las máquinas de GitHub, así que hay que lanzarlo desde otra red.

## 3. Evidencia exigida y control de regresiones

| Tipo de cambio | Evidencia antes de integrar/entregar |
| --- | --- |
| Lógica funcional | Reproducción antes, prueba que detecta el defecto, después correcto y suites vecinas. |
| Navegación/barras/fullscreen | N01–N10 según impacto, rutas reales de eventos; pruebas con dobles no bastan para afirmar fullscreen de WebView real. |
| Adblock/popups/descargas | Fixtures deterministas de página legítima y abusiva, actualización fallida, descarga explícita y límites de memoria; además sitios reales para compatibilidad. |
| Persistencia | Estados válidos/inválidos, migración, cierre abrupto, concurrencia e incógnito; preservar datos del usuario. |
| UI visual | Comparación de capturas con estados normal/foco/pressed/disabled, overscan, texto largo y contraste; mando real cuando cambia geometría/foco. |
| Rendimiento/renderer | Release, mismo dispositivo/proveedor/página, varias repeticiones, app y renderer separados; trazas y métricas antes/después. |
| Dependencias/toolchain | Changelog oficial, matriz mínima/proveedor, suites y APK minificado; comprobar integración real, no solo resolución de Gradle. |
| Documentación | Coherencia, enlaces locales, diff limpio y separación entre implementado y propuesto. |

Suites de partida ya existentes, ampliar según fallo:

- Navegación: BrowserNavigationTest, CursorMenuFocusTest, CursorLayoutRecoveryTest,
  VirtualCursorPointerTest, CursorPointerMouseTest, RemoteInputContractTest, TabRowsTest
  y scripts/test-webview-controls.cjs.
- Pestañas/estado: SingleLiveTabTest, RendererRecoveryTest, AtomicTabSaveTest,
  ExitPersistenceTest e IncognitoSessionTabsTest.
- Bloqueo: AdblockUpdateTest, AdblockCacheTest, AdblockFilterListValidatorTest,
  AdblockListDownloaderTest, AdblockRequestClassifierTest y YouTubeAdblockControllerTest.
- Descargas/bridge: DownloadResourceTest, DownloadBackoffCancellationTest,
  BridgePagePolicyTest, UserActivationTrackerTest,
  IncognitoDownloadTest y scripts/test-home-page-security.cjs.

La estrategia usa pruebas pequeñas para feedback rápido y pruebas de integración
para recorridos reales, con una validación de release antes de distribuir [O1].
No fijar porcentajes de cobertura como sustituto de probar rutas críticas.

Cada PR funcional registra: SHA base, causa, alcance, contratos afectados,
comandos/resultados, SHA de CI, dispositivo/proveedor si procede, riesgos
pendientes y commit(s) a revertir. No marcar un pendiente como ejecutado.
Si aparece una regresión, detener la entrega afectada, conservar evidencia y
revertir el cambio causal o repararlo con prueba reproducible; no superponer
ajustes sin conocer la causa. Las migraciones deben revisarse antes de revertir.

## 4. Política de pestañas y recursos

Separar **seleccionada**, **cargando**, **lista**, **suspendida**, **restaurando** y
**fallida**. El usuario debe entender qué ocurrió y poder reanudar/reintentar.
Conservar URL/historial antes de suspender; si restoreState falla, cargar la URL
con fallback y sin anunciar éxito falso.

Objetivo de diseño: modos Ahorro y Equilibrado con carga en segundo plano
**acotada**, priorizando siempre la pestaña visible. Ahorro parte del modo
actual. Equilibrado debe evaluar una precarga adicional y concederla solo
bajo presupuesto medido, sin dar por seguro un número de WebViews por tener
2 GB. Si hay presión, suspender trabajo de fondo y conservar su estado. Los
umbrales y el modo predeterminado se decidirán con mediciones y validación;
no están implementados por este documento.

Condiciones para cambiar la política actual:

- Consultar isLowRamDevice y medir app + renderer; incluir vídeo/fullscreen.
- Coordinar pauseTimers/resumeTimers a nivel de proceso: son globales y la
  lógica actual depende de una sola vista viva. No copiarla por pestaña al
  añadir concurrencia.
- Limitar estados, bitmaps, tareas, bytes pendientes, red, precargas y caché
  de forma agregada; limitar trabajadores no limita la cola.
- Cancelar navegación/precarga cerrada o sustituida, mantener prioridad de
  interacción y evitar vídeo/audio de fondo no autorizado.
- Probar A→B→A, fallo de restauración, formularios, sesión, scroll, popups,
  pérdida del renderer, cambio de modo y presión de memoria.

La [captura de Inicio en CI](audit/WEBVIEW_MEMORY_CI_20261104.md) documenta el
PSS de app y renderer cuando Android lo entrega; no establece aún un presupuesto
para vídeo o precarga.

## 5. Política contra navegación y descargas abusivas

Adblock de recursos, creación de ventanas, navegación/redirecciones y descargas
son cuatro puntos distintos. Una lista de anuncios no cubre todos ellos.
No confiar solamente en isUserGesture: un clic en un anuncio puede ser un gesto
real y aun así abrir una cadena abusiva.

Diseñar decisiones con origen, pestaña/sesión, acción explícita, destino,
recursos solicitados y política por sitio. No convertir cada redirección HTTP
en un popup ni romper login/OAuth, pagos o enlaces target=_blank legítimos.

| Superficie | Comportamiento objetivo y aceptación |
| --- | --- |
| Reglas adblock | Actualización atómica; conservar última válida; resultados y fecha por fuente claros; reintento al recuperar conexión/primer plano con backoff y sin trabajos duplicados. Probar sesión larga y actualización manual durante carga. |
| Ventanas emergentes | Bloquear aperturas automáticas y ráfagas; controlar ventanas originadas por clic según política del sitio. Contador comprensible y excepción deliberada; ninguna pestaña/vista huérfana. |
| Descargas HTTP/blob/data/stream | Acción nativa Descargar o confirmación con origen, nombre y tipo; política decide antes de encolar. No generar un diálogo por cada anuncio: agrupar/rechazar ráfagas. Tokens de blob no sustituyen la política de todos los tipos de descarga. |
| Instaladores/enlaces externos | No instalar ni abrir aplicaciones por anuncio automáticamente, ni preguntarlo sin una pulsación en la página; preservar descarga/acción explícita del usuario y flujo Android de permisos. |
| Excepciones por sitio | Alcance claro y reversible; no desactivar TLS ni Safe Browsing; preservar login, archivos y reproducción legítimos. |
| Certificados TLS de WebView | Cancelar siempre el error. El aviso de una navegación coincidente permite volver, no continuar. No reemplazar la página por un recurso con otra URL. [Contrato de Android](https://developer.android.com/reference/android/webkit/WebViewClient#onReceivedSslError(android.webkit.WebView,android.webkit.SslErrorHandler,android.net.http.SslError)). |

El bloqueo de una petición debe dejar UI operativa y mensajes limitados; nunca
crear un bucle de recargas, diálogos o pruebas JS que consuman CPU para «ganar»
a la publicidad. Compatibilidad perfecta con todas las webs no es garantizable.

Al combinar motores de reglas, una excepción ordinaria no anula un bloqueo
`$important` válido y una coincidencia ordinaria en un grupo no oculta una
importante de otro. Las condiciones `to=`/`denyallow=` siguen aplicándose tras
restaurar la caché. `json-edit` recorre propiedades propias de los datos, sin
alcanzar prototipos heredados; al eliminar índices de un array conserva la
selección original, aunque venga desordenada o repetida.

## 6. Modernización del motor, UI y dependencias

Evaluar APIs estables de AndroidX WebKit ya disponible: startup asíncrono,
seguimiento de navegación, control de favicons/duplicación y caché de perfil.
Usar feature checks y fallback para cada proveedor. Las notas oficiales de
1.17 describen navegación y control de caché/favicons; no prueban una mejora
para este repositorio sin medir [O4]. No sustituir el motor como primera medida.

La barra superior se renovará con tipografía legible a distancia, iconos
consistentes, superficies y espaciado coherentes, contraste y foco/pressed
visibles, tamaños adecuados al mando y transiciones breves. Conservar todas
sus acciones y relaciones con la barra inferior. Primero capturas de propuesta
y contrato de foco; después estilos; finalmente comportamiento si está
justificado. No migrar todo a Compose ni cambiar librería solo por apariencia.
Las guías TV centran la interacción en el foco [O3].

Antes de cada cambio de dependencias y cada release, consultar fuentes
oficiales actuales. Registrar versión instalada/candidata, canal, cambio útil,
compatibilidad, validación y revert. Por instrucción permanente del propietario
(2026-11-10), actualizar a la última estable oficial disponible sin solicitar
aprobación rutinaria; su disponibilidad basta para iniciar la actualización.
Adaptar consumidores y resolver e informar bloqueos demostrados; no sustituir
estables por alpha/beta/RC/nightly. Separar librerías de UI, WebKit, Room y
AGP/Kotlin/KSP en cambios distintos salvo versiones técnicamente acopladas.
No usar rangos dinámicos ni actualizar todo en lote. Una revisión periódica es
una tarea de mantenimiento propuesta; este documento no crea una automatización.

Medir arranque, respuesta del mando, cambio de pestaña, carga web, memoria y
vídeo. Evaluar Macrobenchmark/Baseline Profiles para rutas nativas; no asumir
que optimizan Blink/JavaScript/decoder. Los benchmarks de rendimiento real se
validan en dispositivo físico [O5]. No inventar mejoras porcentuales ni umbrales
antes de obtener una base repetible.

## Fuentes oficiales consultadas el 2026-10-07

- O1: https://developer.android.com/training/testing/fundamentals/strategies
- O2: https://developer.android.com/training/tv/get-started/navigation
- O3: https://developer.android.com/design/ui/tv/guides/styles/focus-system
- O4: https://developer.android.com/jetpack/androidx/releases/webkit
- O5: https://developer.android.com/topic/performance/baselineprofiles/measure-baselineprofile
- Memoria/renderer/permisos: fuentes y hallazgos en
  [auditoría oficial Android TV](audit/ANDROID_TV_LOW_RESOURCE_AUDIT_20261007.md).


## Sugerencias con puntero y selección de vídeo

Al editar la dirección, Abajo entra en las sugerencias: puntero dentro de la lista
si la página usa puntero, foco por filas en modo D-pad directo. OK elige, Arriba
desde el borde superior vuelve al campo y Atrás conserva el cierre de edición.
El puntero de la página permanece suprimido; el de sugerencias se dibuja encima
de sus filas y se reinicia al cerrar o perder foco. No se envían consultas de
autocompletado a proveedores externos.

Los comandos multimedia priorizan el elemento fullscreen, después vídeos
que intersectan el viewport y su reproducción/área visible, con audio como
alternativa aunque no tenga caja visual. El seek respeta
los rangos DVR; en vídeo de duración finita con metadatos permite currentTime
aunque el proveedor aún no informe rangos. No fuerza seek de un directo sin rango.
VP8, VP9 y AV1 se comprueban por separado; no se deshabilita VP8 por faltar VP9.
La enumeración de decodificadores se comparte una vez por proceso.
**Contrato del propietario (2026-11-02):** «Automática» (predeterminada) ajusta resolución,
fotogramas y profundidad de color a lo que informa el hardware. En «Automática» y en
«Sin límite», VP8, VP9 y AV1 sin decodificador por hardware se anuncian como no
disponibles a las páginas, aunque WebView pueda decodificarlos por software. No cambiar
esta política (incluido dejar que WebView decida en «Sin límite») sin decisión expresa
del propietario.
«Automática» no limita la resolución al tamaño de la ventana o del viewport: la
interfaz de muchas TV 4K se dibuja a 1080p y ese límite ocultaba 1440p y 2160p
(retirado por decisión del propietario, 2026-11-03).
**Listas HLS (2026-12-29):** video.js 8 y hls.js 1.4 eligen la calidad leyendo la lista HLS, sin
consultar el tamaño al navegador, y hls.js 1.7 solo pregunta por encima de 1080p o de 30 fotogramas:
en las pruebas elegían 1080p60 o 4K con un límite de 1080p30, y el ajuste de 720 no les afectaba.
`media_policy.js` les entrega la lista maestra (XMLHttpRequest y `Response.text`) sin las calidades que
superan el mismo límite. Si todas lo superan queda la menor; los códecs bloqueados y las variantes
sin resolución o solo de audio no se tocan, ni tampoco los segmentos. «Sin límite» y YouTube
quedan fuera. Sin efecto: listas leídas como `ArrayBuffer`, en un worker o por el reproductor HLS propio
de WebView, y las que no declaran `FRAME-RATE`, que se tratan como de 30. dash.js 4 tampoco comunica
los fotogramas y conserva 1080p60. Prueba: `scripts/test-media-policy.cjs`. En el emulador
(API 34, WebView 113, ajuste 720, dos rondas), hls.js 1.4 y 1.7 pasan de 4K y 1080p a 720p, y hls.js 1.4 de
perder 18 y 23 fotogramas en 10 s a ninguno. video.js 8 ya elegía 360p en esa página y no cambia.

**Vídeo guardado por adelantado (2026-12-29):** hay servidores que envían rápido a ratos y después más
despacio de lo que el vídeo necesita. video.js 8 guarda poco por delante y se para en ese tramo.
`video_ahead.js` (lo instala `VideoScripts`) lee los segmentos siguientes de la lista que se reproduce y los
deja en la caché de disco de WebView, donde los encuentra el reproductor. Límites deliberados: 6 MB por
delante; una petición cada vez, con las mismas cabeceras
del reproductor y solo mientras este no descarga; cede en cuanto pide otro segmento. Solo vídeo terminado
(`ENDLIST`, sin `BYTERANGE`) que el servidor permita almacenar, y se detiene ante una respuesta distinta de
200 o si la caché no conserva lo leído. No abrir descargas en paralelo para superar el límite de un servidor.

| Emulador API 34, 20 s a 40 Mbps y 70 s a 0,3 Mbps, video.js 8, seis reproducciones de cada una | Sin adelantar | 6 MB | 12 MB (3.1.15) |
|---|---|---|---|
| Reproducciones con parada | 6 de 6 (1-9 s) | 0 de 6 | 0 de 6 |
| Descargado en 92 s | 18,2-20,7 MB | 22,9-28,4 MB | 29,9-31,2 MB |
| Pico de memoria del proceso de la página (PSS) | 110-115 MB | 112-117 MB | 128-134 MB |

Se eligen 6 MB (criterio del propietario: el menor adelanto que evite las paradas de forma repetible). hls.js 1.7 ya
guardaba unos 180 s y no se paró en ninguna variante. No ayuda si el servidor va siempre por debajo de lo que pide
el vídeo, si prohíbe almacenar (`no-store`), en directos, ni con reproductores que no usan XMLHttpRequest. No medido
en las webs que motivaron el cambio ni en una TV física.

Fallos de la 3.1.15 corregidos el 2026-12-29, y por qué importaban:
- Las cabeceras del reproductor (una clave, por ejemplo) se enviaban también si el segmento estaba en otro servidor o
  el servidor redirigía. Con cabeceras propias o credenciales solo se adelanta en el mismo origen y sin redirecciones.
- El límite se comprobaba entre segmentos, no dentro: con segmentos grandes se superaba. Se mira el tamaño antes y se corta durante la lectura.
- Seguía leyendo con la página oculta, el vídeo cerrado o una pausa larga. Ahora se detiene; una pausa de menos de un minuto no lo para.
- No respetaba los filtros que la página recibe del bloqueador (`no-fetch-if`, `no-xhr-if`): lo que bloquean tampoco se adelanta.
- Las listas de vídeos anteriores se acumulaban en memoria. Se conservan 12.000 segmentos como mucho.
- Un objeto XMLHttpRequest reutilizado o varios reproductores en la página detenían el adelanto o seguían al vídeo equivocado.

Pruebas: `scripts/test-video-ahead.cjs` y `scripts/test-video-filters.cjs`, que usa un Chromium real y los scripts juntos
porque ninguno de estos fallos aparecía probándolos por separado. Reversión: quitar la instalación de
`video_ahead.js` en `BrowserWebView`.

**Página oculta detrás del vídeo (2026-12-29):** en la TV del propietario (Android 14, WebView 159, la 3.1.14)
la ventana se redibujaba a 60 por segundo durante el vídeo y la app usaba cerca de un núcleo. En el emulador
una página quieta no redibuja nada y un vídeo de 24 redibuja 24; lo que mantiene los 60 es cualquier elemento
de la web que se mueva, aunque el vídeo a pantalla completa lo tape. `fullscreen_quiet.js` oculta la página
con `visibility` mientras dura la pantalla completa: no cambia tamaños ni posiciones, no toca lo que hay
dentro del reproductor y deja visibles los diálogos y menús que se abren encima.

| Emulador, vídeo de 24 a pantalla completa y algo moviéndose detrás, dos rondas alternadas | 3.1.14 | Compilación de 5318cfc5 |
|---|---|---|
| Redibujados por segundo, API 34 | 59-60 | 24 (34 si lo mueve JavaScript) |
| Redibujados por segundo, API 36 | 59-60 | 24 |
| Procesador de la app, de un núcleo | 22-34 % | 10-13 % |

No actúa si el vídeo no está a pantalla completa ni sobre lo que se mueve dentro del propio reproductor.
Prueba: `scripts/test-fullscreen-quiet.cjs`.

**Pantalla a los fotogramas del vídeo (2026-12-29):** una película de 24 en una pantalla de 60 Hz repite unos
fotogramas dos veces y otros tres, y los movimientos lentos se ven a tirones. `video_rate.js` mide los
fotogramas de los vídeos de diez minutos o más y `VideoFrameRate` pide, solo a pantalla completa, el modo de
la misma resolución que los muestra por igual (24 a 24 Hz, 25 a 50 Hz; 30 y 60 se quedan en 60). Al salir se
vuelve al modo normal. Se usa `preferredDisplayModeId`, la vía que Android indica para cambios de modo
visibles en TV: la pantalla puede quedar en negro uno o dos segundos. Si el vídeo cambia por otro sin
frecuencia conocida, es corto o se reproduce a otra velocidad, vuelve al modo normal: la 3.1.15 conservaba la del vídeo anterior. Se apaga en Ajustes y no actúa si la
TV tiene «Igualar frecuencia de fotogramas» en «Nunca». El cambio de modo no está probado en una TV física.
Pruebas: `VideoFrameRateTest` y `scripts/test-video-rate.cjs`.
Fuente: https://developer.android.com/media/optimize/performance/frame-rate

**Cambio de listas del bloqueador (2026-12-29):** al sustituir unas listas por otras, una consulta en curso podía
encontrar cerrado el motor anterior y dejar pasar la petición. Ya ocurría en la 3.1.14. Ahora repite la consulta con el
motor nuevo. Cambiando de listas sin parar en el emulador, la 3.1.15 dejó pasar 3.111 de 5.935.937 consultas que debía
bloquear y el arreglo ninguna de 5.363.111. En uso normal las listas cambian pocas veces al día. Prueba: `AdblockDecisionCacheTest`.
La caché de decisiones conserva su tamaño: con las listas reales acertó en el 2,9 % y el 1,5 % de las consultas en dos
visitas, y cada consulta nueva costó 0,24-0,41 ms de media en el emulador.

Para vídeo de 10 bits, el límite de resolución y fotogramas debe venir del mismo
decodificador que declara el perfil de 10 bits; no combinar capacidades de dos
decodificadores para anunciar una combinación inexistente.
Las consultas permitidas de `mediaCapabilities.decodingInfo` conservan la promesa
y el resultado originales de WebView, incluidos `smooth`, `powerEfficient` y el
acceso DRM. La presencia de un decodificador no prueba fluidez ni eficiencia;
no sustituir esas respuestas por valores positivos ni añadir otra continuación.
YouTube conserva el reproductor de su web móvil, con las mismas rutas de filtros,
scriptlets y bloqueo de ventanas. Se descartan reproductores que desvíen peticiones
fuera del bloqueador. No se añade Media3 ni un reproductor YouTube incrustado.
El control de iframes de otro origen y la calidad adaptativa siguen dependiendo
del reproductor y del proveedor WebView.
Fuentes: https://developer.android.com/training/tv/get-started/navigation ;
https://html.spec.whatwg.org/multipage/media.html#dom-media-currenttime ;
https://developer.android.com/reference/android/media/MediaCodecInfo .
Prueba física con mando/teclado/proveedor WebView pendiente.


## Aviso de actualizaciones de la aplicación

El workflow de publicación distingue un resultado «no existe» de un error al
consultar GitHub. Antes de crear la release fija una etiqueta nueva al SHA del
APK verificado; no mueve etiquetas ni sobrescribe archivos existentes. Si la
publicación falla después de fijarla, comprobar su SHA y el estado de la release
antes de continuar manualmente; el workflow no borra ni reutiliza esa etiqueta.

La variante `generic` comprueba nuevas releases firmadas cada 24 horas. Mientras
la ventana está activa, un único temporizador dispara la siguiente comprobación;
se cancela al pausar y se recalcula al volver. Un fallo guarda un aplazamiento de
una hora que también se respeta al volver a la app o recuperar la conexión. Una release detectada durante
fullscreen o en segundo plano se conserva hasta poder mostrar el diálogo al salir
del vídeo o volver a la app. No se retrasa otra comprobación 24 horas hasta mostrar
ese aviso; una recreación anterior vuelve a comprobar. No se consulta ni muestra
en incógnito, `google` o `foss`, ni se instala sin aceptación del usuario. El aviso
y Ajustes comparten la descarga aceptada mientras vive la ventana. Si el sistema
pide autorización para instalar, se vuelve a verificar el APK antes de continuar;
rechazar el permiso no abre Ajustes otra vez por sí solo.

## Base de filtros sin conexión y trabajo repetido

En primera instalación o si faltan textos válidos, la suscripción predeterminada
puede recuperar las siete listas de `assets/adblock/baseline`. El manifiesto fija
fecha, fuentes, tamaños y SHA-256 del texto original comprimido. Los payloads
gzip usan extensión `.filterdata` y `noCompress` para evitar el tratamiento
implícito de `.gz` por Android y una segunda capa de compresión del APK. Se validan antes
de componer los `!#if`/`!#include` con el mismo preprocesador del runtime.
La copia válida guardada tiene prioridad; una suscripción personalizada no recibe
silenciosamente las reglas predeterminadas. La base no se marca como descarga
actualizada y no retrasa los reintentos existentes. Los fallos de actualización
mantienen el motor instalado; los siguientes arranques usan la caché compilada.

La recuperación local y la compilación se ejecutan en IO. Con bloqueo global
activado, el arranque espera de forma suspendida ese intento local antes de abrir
la página inicial; no espera la descarga. La señal se libera también en fallo o
cancelación. No garantiza bloqueo de todas las webs ni una actualización vigente
cuando no hay red. El paquete de fuentes comprimidas añade aproximadamente 2 MB;
el tamaño final de APK y el coste de primer arranque se comprueban por separado.

Las mutaciones cosméticas se agrupan por elemento y subárbol para evitar recorrer
repetidamente el mismo árbol dentro del lote de 250 ms. Se conservan las clases,
IDs, scriptlets, el límite existente de nombres y las posteriores mutaciones.
La prueba sintética de 100 avisos reduce 100 recorridos de ese subárbol a uno;
no es una medición de FPS, memoria ni tiempo en TV. YouTube conserva su filtro
dedicado, fuera de esta ruta de ocultación genérica, y aplica además los scriptlets
de las listas (2026-12-26): así un cambio de YouTube se corrige sin publicar un APK.
Ajustes permite desactivar solo esos scriptlets; el filtro dedicado sigue activo.
`page_filters.js` se registra antes que `youtube_adblock.js`, que envuelve las
funciones JSON. Pruebas: `scripts/test-page-filters.cjs`,
`scripts/test-youtube-adblock.cjs`, `YouTubeAdblockControllerTest`, `MainSettingsFocusTest`.

Guías oficiales: https://developer.android.com/topic/architecture/data-layer/offline-first
(local antes de red) y https://developer.android.com/topic/performance/threads
(trabajo costoso fuera de Main). Medición física de arranque, app/renderer y sitios
reales pendiente; no añadir timers, precargas o cambios de límites por intuición.

## Cobertura en toda la web con coste de TV (2026-12-26)

Cada fila indica qué se cambió, por qué y con qué se comprobó. Las medidas son del motor
nativo en x86, no de una TV; en TV quedan pendientes memoria, arranque y sitios reales.

| Cambio | Motivo | Comprobación |
|---|---|---|
| Listas AdGuard Base (sin EasyList) y AdGuard español/portugués | Cubren hosts publicitarios que las siete listas no bloquean: 95,9 % frente a 46,4 % en 4.914 hosts. La muestra es del propio catálogo de AdGuard; en la de otra lista (HaGeZi Pro) la mejora es de 35,6 % a 36,1 % | Medición con las listas de ese día |
| Las reglas que bloquean un servidor entero (`||host^`, sola o con una de `$third-party`, `$popup`, `$all`, `$document`) se guardan en una tabla de números (`native/adblock-jni/src/hosts.rs`) | Son más de la mitad de las reglas de red y el motor guardaba un registro completo por cada una. Ahorra memoria sin quitar ninguna regla. Las excepciones y los reemplazos los sigue decidiendo el motor | 430.496 peticiones con las nueve listas reales, la mitad solo ventanas emergentes, páginas y scripts: cero diferencias con el motor sin tabla. Prueba Rust `hostname_rules_decide_as_the_engine_does_and_survive_the_cache` |
| Las dos listas son opcionales y no van en el APK | Si su servidor falla, las otras siete deben actualizarse igual. Se piden de nuevo a las seis horas. Sin la primera descarga, la cobertura es la anterior | `AdblockUpdateTest` |
| No tienen permiso para scriptlets `trusted-*` | Solo lo tienen las listas de uBlock Origin, como en uBlock Origin | `RustAdBlockEngineTest` |
| `set-cookie-reload`, `prevent-refresh` y `close-window` | Las listas de AdGuard los nombran y sin ellos esas reglas no hacen nada. `set-cookie-reload` recarga una vez y solo admite valores inofensivos | `scripts/test-page-filters.cjs` |
| Los scripts del navegador no dejan ningún nombre en `window` (`InjectedScript.SHARED`) | Con la app abierta en un emulador, una página encontraba 14 nombres nuestros: fijos en la 3.1.13, aleatorios después, pero igual de anómalos. El estado compartido es ahora la respuesta de `Function.prototype.toString` a una función con nombre aleatorio, y el canal de descargas se retira de la página como ya se hacía con el de filtros | `scripts/test-*.cjs`, `InjectedScriptTest`, `YouTubeAdblockControllerTest` |
| Las funciones de vídeo y de YouTube que se sustituyen muestran el texto original | `canPlayType`, `isTypeSupported`, `JSON.parse` en YouTube y otras respondían `function () { [native code] }`, sin su nombre: bastaba leerlas para saber que estaban cambiadas | `scripts/test-media-policy.cjs`, `scripts/test-youtube-adblock.cjs` |
| La página no ve la hoja que oculta anuncios al leer `document.adoptedStyleSheets`, y la hoja genérica se crea con su primera regla | El texto de esa hoja nombraba todas las reglas en uso: un detector solo tenía que leerlo. Crear la hoja tarde evita trabajo en los iframes sin nada que ocultar | `scripts/test-page-filters.cjs`. En Chromium, 31 operaciones sobre la lista (añadir, quitar, ordenar, valores erróneos) responden como sin bloqueador, salvo el texto de un `TypeError` |
| El recorrido de clases e identificadores lee atributos en vez de `classList`, separa una vez cada texto repetido y consulta el reloj cada 16 elementos | Era casi todo el JavaScript que el bloqueador ejecuta en una página. Leer el reloj costaba más que leer el elemento, y `classList` crea un objeto por cada uno | `scripts/test-page-filters.cjs` y la tabla de coste al navegar |
| El sustituto de Google Publisher Tag responde «sin anuncio» | Antes no avisaba nunca: las páginas que esperan `slotRenderEnded` se quedaban esperando, y faltaban valores (`enums`, `_loaded_`) que delatan al sustituto | `scripts/test-adblock-surrogates.cjs` |

Coste en el motor:

| | Siete listas, antes | Nueve listas, sin la tabla | Nueve listas, con la tabla |
|---|---|---|---|
| Motor serializado | 9.335 KB | 13.808 KB | 9.857 KB |
| Pico de memoria al compilar | +40 MB | +65 MB | +57 MB |
| Tiempo de compilación | 296 ms | 367-497 ms | 250-387 ms |

Coste al navegar, en Chromium con la CPU cuatro veces más lenta, una página de 9.000 elementos y
ocho iframes, mediana de nueve cargas alternadas:

| | Antes | Ahora |
|---|---|---|
| JavaScript durante la carga | 131 ms | 83 ms |
| De ello, antes del primer script de la página | 34 ms | 29 ms |

El trabajo en cada iframe (unos 11 ms) y el cálculo de estilos no cambian de forma medible. Se probó a agrupar los selectores
`[class^="…"]` con `:is()`: la diferencia (unos 3 ms de 33) quedaba dentro de la variación entre
ejecuciones y no se incorporó.

Se descartó recortar las reglas de ocultación de AdGuard Base (decisión del propietario, 2026-12-26):
ahorraba 2 MB, pero dejaba a la vista anuncios que sirve la propia página. El tiempo por petición
varía entre ejecuciones más que entre configuraciones, así que no se afirma mejora ni pérdida de
velocidad al navegar.

Con la app abierta en emuladores de Android 16 (WebView 133), alternando versiones en el mismo
emulador, nueve cargas de cada web (Infobae, Marca, Daily Mail y Speedtest; suma de medianas):

| | 3.1.13 | Esta rama | Sin bloqueador |
|---|---|---|---|
| Peticiones que llegan a la red | 380 | 385 | 1.375 |
| Datos descargados | 11,2 MB | 11,2 MB | 21,3 MB |
| JavaScript ejecutado | 4,8 s | 4,9 s | 14,8 s |
| Trabajo total de la página | 13,1 s | 12,5 s | 34,7 s |
| Memoria del proceso de la app (mediana) | 115 MB | 122 MB | 144 MB |

La rama no navega más rápido que la 3.1.13: las diferencias entre ambas están dentro de la variación.
El abaratamiento del recorrido solo se nota en la página de prueba. Las dos listas nuevas cuestan unos
7 MB en la app. El script de la prueba está en la rama `auditoria/app-en-emulador`. YouTube, Fandom y
los sitios con DataDome rechazan a los servidores de GitHub también sin bloqueador, y quedan sin probar.

Lo que una página todavía puede detectar: que un elemento con nombre de anuncio está oculto, y las
funciones sustituidas (también la lectura de `adoptedStyleSheets`) si las compara con las de un
iframe limpio. WebView no ofrece un modo de evitarlo sin perder esas funciones.

Qué se escapa todavía, contrastado con catálogos ajenos a las listas del navegador:

- De 30 direcciones habituales de anuncios y rastreo se bloquean 27.
- De los 12.785 hosts de HaGeZi Pro que no se bloquean, los revisados son sobre todo tiendas falsas,
  suplantaciones, casinos y telemetría de teléfonos, no anuncios incrustados en páginas.
- El catálogo de Disconnect incluye 499 hosts de Admiral, un proveedor de avisos contra
  bloqueadores, que no se bloquean por nombre. uBlock Origin los trata con scriptlets por sitio, que
  ya se aplican; bloquear los hosts puede activar su aviso de reserva y aquí no hay forma de probarlo
  en sitios reales, así que no se añaden.

## Filtrado de la web general: tipos, avisos y respuestas falsas (2026-12-27)

Punto de partida: una auditoría estática sobre `377d3fa`. Cada punto se comprobó antes de tocar código.
Las cabeceras se midieron con un WebView sin filtros en webs reales (WebView 83, 16 webs; WebView
133, 10 webs): 5.459 peticiones, comparando lo que recibe la aplicación con el tipo real que da el
navegador. De las 2.661 que las listas bloquean, antes salían seis y ahora ninguna.

| Cambio | Motivo | Comprobación |
|---|---|---|
| El tipo de una petición que acepta cualquier cosa (`Accept: */*`) se deduce del método, `Origin`, `Range` y la extensión (`AdblockRequestClassifier`) | WebView no entrega `Sec-Fetch-Dest`: los `fetch`, XHR y scripts sin extensión se quedaban sin tipo y las reglas `$xhr` y `$script` no les afectaban. Tampoco las de `$xhr,method=head`, que detectan los servidores de ventanas emergentes de las webs de vídeo por sus sondeos. Tipo correcto: del 70 % al 95 %. Bloqueadas a las que les faltaba el sustituto de la lista: de 140 a 68. Ninguna nueva bloqueada de más | `AdblockRequestClassifierTest` y la medición |
| `navigator.sendBeacon` pregunta al motor con el tipo `ping` | En la red es un POST igual que otro: las reglas `$ping` no se aplicaban. Eran dos de las seis que salían. Uno bloqueado responde `true`, como si estuviera en cola | `scripts/test-page-filters.cjs`, `PageBridgeSurfaceTest` |
| Sin `Referer`, el sitio se toma de `Origin`, también en service workers | Con `no-referrer` la petición de un service worker pasaba sin filtrar. `Origin` da el sitio exacto, sin suponer nada. Sin ninguno de los dos sigue pasando | `ServiceWorkerFilterTest` |
| Una imagen bloqueada que pide un script recibe la imagen vacía | Los detectores piden un píxel publicitario con `fetch` y miran si falla | `ServiceWorkerFilterTest` |
| Las respuestas falsas de `no-fetch-if` y `no-xhr-if` son como las reales | Faltaban dirección, tipo, cabeceras y `responseType`; el objeto XHR quedaba con propiedades propias y, si la página lo reutilizaba, la petición real devolvía el texto falso | `scripts/test-page-filters.cjs`. En Chromium, 13 comparaciones con una respuesta real: antes fallaban las 13 |
| `no-fetch-if` admite el tercer argumento (`opaque`, `cors`, JSON) | Las listas lo usan en unas 60 reglas y se ignoraba | `scripts/test-page-filters.cjs` |
| Los accesores de `set-constant`, `abort-*` y similares se leen como los del navegador y conservan si la propiedad se enumera | Bastaba leer el `get` de una propiedad para ver el código del bloqueador | `scripts/test-page-filters.cjs`, `scripts/test-youtube-adblock.cjs` |
| Lista de privacidad de uBlock Origin, opcional y fuera del APK | Es una de sus listas por defecto. Ocupa 119 KB más en el motor (1 %). En las 16 webs no bloqueó nada nuevo: su valor son 314 reglas para sitios concretos | `AdblockUpdateTest` |

Probar varios tipos a la vez se descartó: bloqueaba 20 peticiones de más en WebView 83, entre ellas permisos de
cookies y el acceso a contenido de un periódico.

Comparación de `c69a63b` con `377d3fa` alternadas en el mismo emulador (API 36, x86_64), dos cargas por versión:
diez webs (CNN, Daily Mail, Dailymotion, IGN, Independent, La Nación, Marca, Speedtest, The Guardian
y Twitch) muestran lo mismo en las capturas y un texto de longitud parecida. Los scripts suman 29,3 s frente a 29,1 s y el
hilo principal 82,5 s frente a 80,6 s, dentro de lo que varía una misma versión. La memoria de la página, con
una a tres muestras en ocho de ellas, no muestra aumento. No es una medida de fluidez en una TV. El emulador se
cerró al abrir MSN con la versión anterior, así que esa web no se comparó.

Puntos de la auditoría que no se confirmaron o no compensan:

- El puente no aparece en un iframe `about:blank`, `srcdoc` o `blob:` (comprobado con la aplicación en
  API 36), ni existe allí antes de que el script lo retire.
- Las librerías que tenían sustituto sin usar ya lo reciben: las listas nombran `apstag`, `ad_status`,
  Nitropay, Fingerprint2 y AdThrive con `$redirect`.
- Consultar el motor cuesta unos 22 µs por petición en x86: 600 peticiones son 13 ms en total, así que la
  cola del motor no retrasa la carga. La tabla de servidores ya se consulta antes.
- Una página que añade 20 tarjetas con clases nuevas en cada fotograma, con la CPU cuatro veces más
  lenta y 2 ms por consulta, no pierde fotogramas: 482 en ocho segundos con y sin filtros.
- La doble envoltura de `JSON.parse` en YouTube añade 0,3 µs por llamada.
- WebSocket no pasa por el filtro de red de WebView. En esas webs solo los abrieron el chat de Twitch y la propia prueba de Speedtest, y las
  listas tienen unas once reglas propias. No se sustituye `WebSocket` en todas las páginas por ello.

## Lo que aún salía y los detectores de bloqueadores (2026-12-28)

Punto de partida: la 3.1.14 (`7bfa0e03`) en el emulador (API 36, x86_64), anotando cada petición que
llega a la red en 48 webs (cuatro solo mostraron su comprobación de acceso). Las que quedan sin bloquear son
sobre todo contenido, permisos de cookies y muros de pago.

| Cambio | Motivo | Comprobación |
|---|---|---|
| Lista AdGuard Tracking Protection, opcional y fuera del APK | Conoce los rastreadores que una web sirve con su propio nombre. De las peticiones que salían habría parado 48 en 19 webs: Washington Post, Marca, El Mundo, Twitch, Pluto TV, Tubi, Fox News, NYT y otras. No deja pasar ninguna que hoy se bloquea. EasyPrivacy sigue: 28.917 de sus reglas no están en ella | `AdblockUpdateTest` y las listas reales sobre las peticiones anotadas |
| Tres excepciones propias a esa lista (`vtm.js` y `voonto.js` de Vocento, `Bootstrap.js` de ESPN) | AdGuard ya exceptúa `voonto.js` en ABC, pero solo en la ruta `latest`, y ABC lo pide con número de versión. En el emulador, sin esos archivos ABC no llegaba a pedir los scripts de su menú, vídeo y cuenta, y ESPN no pedía los de su cuenta y vídeo. Los rastreadores que esos archivos piden siguen bloqueados | `AdblockUpdateTest` y la aplicación en el emulador |
| Las reglas `servidor$image` van a la tabla de servidores (`hosts.rs`, contenedor `VIRO5`) | La lista trae 40.903, de rastreadores de correo, que en el motor ocupan 2 MB. Con la tabla, el motor pasa de 10.391 a 12.319 KB en vez de 14.409, y la memoria del proceso en x86 de 66 a 72 MB en vez de 82. Bloquean solo si el servidor de la imagen es ese, no si su nombre aparece en otra parte de la dirección. Los nombres de archivo (`ad.jpg$image`) siguen en el motor | `image_rules_for_a_whole_hostname_match_images_of_that_host_only` |
| El límite conjunto de texto sube de 16 a 24 millones de caracteres | Las listas suman 17,6 MB. Con el límite anterior, la última se quedaba fuera | `AdblockUpdateTest` |
| Las reglas genéricas de ocultación no tocan lo que está fuera de la pantalla o mide un píxel, y un bloque vacío puesto en `body` no se consulta hasta que recibe contenido | Es la trampa habitual: añadir un elemento con nombre de anuncio y mirar si desaparece. De 47 nombres habituales se delataban 18, en cada una de cuatro formas; ahora ninguno. Un anuncio real no está en esos sitios y un bloque vacío no muestra nada | `scripts/test-page-filters.cjs` y Chromium con el motor y las listas reales |
| Una petición `HEAD` a una librería sustituida responde con el tamaño de la real | `adblock-checker` mira ese tamaño. De nueve librerías de detección publicadas en npm era la única que acertaba | `BackgroundPageBlockingTest` y la aplicación en el emulador: el tamaño se declara en el cuerpo, porque WebView antepone el suyo a una cabecera `Content-Length` (`0, 160000`) |
| Los avisos de `<a ping>` no salen nunca | Solo cuentan a un tercero qué enlace se pulsó. El enlace funciona igual. uBlock Origin también los desactiva por defecto. `sendBeacon` sigue dependiendo de las listas | `BackgroundPageBlockingTest` |

Comparación con la 3.1.14 dentro de la aplicación (emulador x86_64, API 36, las dos versiones alternadas; los
archivos de vídeo no se descargan). Son lecturas de emulador, no de una TV:

- 37 webs mostraron su contenido con las dos versiones, sin avisos de bloqueador. Amazon, Reddit, As y Weather
  rechazan al emulador también con la 3.1.14. Goal y Flashscore cerraban el emulador de API 36 con
  `swiftshader_indirect`; con `swangle_indirect`, o en API 34, se leyeron cuatro veces con cada versión.
- La Vanguardia llega a veces casi vacía, con etiquetas `esi:include` que su servidor no procesó, y Neowin pide
  verificación en la primera visita. Ocurre con las dos versiones.
- En las 23 webs válidas de la primera tanda, sin contar las que perdían funciones: 3.159 peticiones frente a 3.255
  y 79 MB frente a 85. El tiempo de scripts y de carga varía demasiado entre lecturas para sacar conclusiones.
- Pico de memoria al descargar y compilar las listas con 1,5 GB de RAM (API 30), dos lecturas: 296 y 294 MB frente a
  284 y 271. El sistema no cerró la aplicación. La lista añadida cuesta esa diferencia.

Límites conocidos:

- Las listas dejan pasar a propósito GPT, `apstag`, `prebid` o Google Tag Manager en webs que se rompen
  sin ellos (37 webs para GPT en EasyList, 449 para Tag Manager). Se respetan.
- Un detector que mida un bloque visible, con contenido y con nombre de anuncio sigue acertando: es
  indistinguible de un anuncio.
- Siguen saliendo telemetrías propias sin regla en ninguna lista, como el envío de datos de Braze en Tubi
  (`sdk.iad-01.braze.com`) o la identidad de Fox (`prod.idgraph.dt.fox`).

Descartado:

- Responder vacío con 200 a todos los scripts bloqueados: una web puede tomarlo por cargado y fallar después.
- Bloquear todos los `sendBeacon`: algunas webs guardan con ellos por dónde va un vídeo.
- Una lista propia con las telemetrías sueltas: habría que mantenerla a mano y cambian sin aviso.

## Velocidad de carga: conexión anticipada y caché (2026-12-28)

Medido en GitHub Actions con un emulador API 37 (WebView 145, 40 ms de latencia añadida), versiones
alternadas. Sirve para comparar versiones; no es una medida en TV. La ejecución es
[52400314596](https://github.com/ReinierTutoriales/VireoBrowserTV/actions/runs/52400314596), de la rama
`medicion/conexion-anticipada`.

| Cambio | Motivo | Comprobación |
|---|---|---|
| Al enfocar una tarjeta de Inicio o una sugerencia durante 200 ms, y al empezar a escribir una búsqueda, se abre la conexión con ese servidor sin pedir la página (`ConnectionWarmup`) | Buscar el servidor y negociar TLS ocupa el tiempo en que el foco ya señala el destino | `ConnectionWarmupTest`, `AddressSuggestionsFocusTest`, `NativeHomeTest` y la medición de abajo |
| Nunca en modo privado, que se comprueba al recibir el foco y otra vez justo antes de conectar; tampoco con nombres locales ni direcciones IP | Un destino que no se abre no debe saber que se miró, y la red de casa no se sondea | `ConnectionWarmupTest` |
| La caché web pasa a 128 MB donde WebView permite elegirla (151 o posterior), con 1 GB libre además de lo que ocupará. Con menos espacio vuelve al tamaño de WebView, y nunca se reduce uno mayor. El proceso privado no la cambia (`WebViewNetwork.sizeCache`) | Con 20 MB, la segunda visita vuelve a descargar casi todo | `WebCacheSizeTest` y la medición de abajo |

Conexión anticipada, `baecf01` frente a la 3.1.14: ocho webs abiertas con el mando desde Inicio, 48 cargas
por versión, medianas. El foco estuvo más de un segundo en la tarjeta: si se pulsa OK al llegar, la ganancia es menor.

| | 3.1.14 | Con conexión anticipada |
|---|---|---|
| Primera respuesta | 507 ms | 150 ms |
| Primer contenido visible | 1026 ms | 630 ms |
| Carga completa | 2410 ms | 2046 ms |

Las ocho mejoran en las tres medidas.

Caché, 13 webs visitadas dos veces, tres rondas por tamaño. El tamaño se fijó con una opción de Chromium,
porque la WebView del emulador no tiene la API. Segunda visita, mínimo y máximo de las rondas:

| | Tamaño de WebView | 128 MB |
|---|---|---|
| Descargado | 56–62 MB | 7–10 MB |
| Peticiones a la red | 1132–1403 | 334–366 |
| Primer contenido visible | 732–952 ms | 668–700 ms |
| Documento listo | 1822–1894 ms | 1143–1245 ms |
| Carga completa | 2663–2745 ms | 1997–2818 ms |

La primera visita no mejora y la carga completa no muestra una ganancia clara. En disco, contando el código
compilado, pasa de unos 38 MB a entre 158 y 189 MB.

La API se probó con la aplicación en marcha en un emulador API 34 con una compilación de Chromium WebView
162 ([52424062594](https://github.com/ReinierTutoriales/VireoBrowserTV/actions/runs/52424062594), rama
`auditoria/cache-ampliada`). Una página local descarga 90 archivos de 1 MB:

- La segunda visita, en un proceso nuevo, no descarga ninguno; la 3.1.14 vuelve a descargar 78.
- Con unos 670 MB libres vuelve al tamaño de WebView, y al recuperar el espacio se amplía otra vez.
- El modo privado usa su propia caché, que no se amplía ni lee la normal.
- En esa versión el tamaño de WebView ya no es fijo: la 3.1.14 ocupó 19 MB en el primer arranque y 73 en el
  segundo. Donde WebView elija más, la ganancia será menor.

Esa compilación lleva aserciones que las publicadas no ejecutan. Una cierra la aplicación, también la 3.1.14,
si una página necesita WebView antes de que acabe su arranque asíncrono (`StartupTasksRunner`). La prueba lo evita
con `--webview-run-startup-tasks-sync`. En el código de WebView, la línea que sigue a esa aserción ya trata el caso.

### Lo que WebView usa ya sin que la aplicación lo active

Con WebView 145 y 13 webs, unas 1820 peticiones de red por ronda: 22 % por HTTP/3, 75 % por HTTP/2 y cuatro
peticiones por HTTP/1.1. Salvo 21 por ronda, las conexiones usan TLS 1.3 o QUIC, casi siempre con intercambio de
claves poscuántico (X25519MLKEM768). Las respuestas comprimidas llegan en Brotli, gzip y Zstandard. El servidor de
cada web elige entre ellos; el DNS privado es un ajuste de Android.

### Descartado tras medirlo

| Idea | Resultado | Decisión |
|---|---|---|
| Atrás instantáneo (`BackForwardCache` de WebView, apagado de serie) | Ocho de nueve webs vuelven sin recargar, en unos 50 ms; sin él, el primer contenido tarda 357–422 ms. El proceso de la página pasa de 235–259 MB a 357–369 MB ([52420451745](https://github.com/ReinierTutoriales/VireoBrowserTV/actions/runs/52420451745)) | No se activa: unos 110 MB más, con las TV de poca memoria como límite, por unas décimas de segundo |
| Probar HTTP/3 desde la primera visita | Las mismas peticiones por HTTP/3 (389–395 frente a 394–399 por ronda) y sin ventaja: el primer contenido mejora en 6 de 14 webs y la carga en 8 ([52425287905](https://github.com/ReinierTutoriales/VireoBrowserTV/actions/runs/52425287905)) | No se añade `Profile.preferQuicFor`. El Chromium actual ya lo intenta de serie |

Cargar páginas enteras por adelantado no se ha medido ni se usa: gasta memoria y habría que demostrar antes que
esas peticiones pasan por el bloqueador.

### Todo junto frente a la 3.1.14

`integracion/revision-conjunta` (`af77a18d`: bloqueador, seguridad, repaso y conexión anticipada, sin la caché
ampliada) abierta igual que arriba con el mando, con el bloqueador activo y WebView 145. Siete webs, medianas de 41
y 42 cargas ([52425287905](https://github.com/ReinierTutoriales/VireoBrowserTV/actions/runs/52425287905)):

| | 3.1.14 | Unión |
|---|---|---|
| Primera respuesta | 363 ms | 136 ms |
| Primer contenido visible | 908 ms | 552 ms |
| Carga completa | 2203 ms | 1799 ms |

El primer contenido mejora en las siete. La carga completa mejora en seis; Speedtest pasa de 1813 a 1932 ms. La
Vanguardia quedó fuera: respondió con una página casi vacía a las dos versiones.

Pendiente: medir memoria y tiempos en una TV.

## Segunda auditoría de código (2026-12-23)

- Una sublista con título y sin reglas todavía se acepta. uBlock Origin incluyó el 2026-12-28 `filters-2027.txt`
  vacía; se rechazaba y su lista principal entera dejaba de actualizarse, con las reglas anteriores en uso. Visto en
  el emulador con la 3.1.14 y ese mismo día. Una lista principal sin reglas se sigue rechazando. Pruebas:
  `AdblockFilterListValidatorTest`, `AdblockListDownloaderTest`.
- Una página que asigna `document.adoptedStyleSheets` conserva la hoja que oculta anuncios
  (`page_filters.js`). Prueba: `scripts/test-page-filters.cjs`.
- Los scripts del navegador no dejan nombres enumerables en `window`, y las funciones que
  sustituyen siguen mostrándose como nativas. Pruebas: `scripts/test-*.cjs`.
- Una descarga guardada como activa sin tarea que la ejecute se lista como fallida y puede
  eliminarse; una que aún conecta ofrece Cancelar. Prueba: `DownloadStateTest`.
- Al cerrar una pestaña con su ventana emergente al lado, su WebView se suelta antes de mostrar
  la emergente. Una pestaña que navegó detrás de su emergente muestra su dirección actual.
  Prueba: `BrowserNavigationTest`.
- El receptor DLNA rechaza un volumen o una posición que no puede leer en vez de aplicar 100 o 0,
  sigue las redirecciones al cargar fotos y mantiene visibles los controles mientras se usan.
  Pruebas: `DlnaMediaRendererServerTest`, `DlnaPlayerDialogTest`.
- El volumen cero de un vídeo enviado desde el teléfono se informa como cero. Prueba:
  `scripts/test-webview-controls.cjs`.
- Una ventana que su página escribe o genera (recibo, impresión, blob) se muestra, y una de pago o
  acceso dispone de 8 s para cargar; si sigue vacía se cierra. Pruebas: `BrowserNavigationTest`,
  `scripts/test-webview-controls.cjs`.
- Solo la petición GET de los scripts estáticos `google-adsense.js`, `ads.js` y `wp-banners.js` de
  `https://www.adblockanalytics.com/` omite las reglas. Los dos últimos los permite la lista de rastreo de AdGuard,
  que es opcional: sin ella EasyList los bloquea y la página detecta el bloqueador. Los informes, las variantes con parámetros y otros subdominios pasan por las listas. Prueba: `AdblockDecisionCacheTest`.
- Las reglas de un reproductor incrustado se aplican a las peticiones de su propio iframe, y las
  excepciones genéricas `#@#` de las listas dejan visibles los elementos cebo. Pruebas:
  `AdblockRequestClassifierTest`, `RustAdBlockEngineTest` y las pruebas Rust del puente.
- Un fallo de red o del servidor no cambia la pantalla que conocen los teléfonos vinculados; sus
  órdenes solo llegan a la pestaña del envío, y una pausa durante la carga se respeta. Pruebas:
  `LoungeSessionTest`, `YouTubeCastReceiverTest`, `DlnaPlayerDialogTest`.
- La fila enfocada respeta el margen inferior seguro y borrar un favorito o una descarga deja el foco
  en el vecino. Pruebas: `SettingsTabsTest`, `FavoritesPanelTest`, `DownloadDeletionTest`.

## Avisos, dirección visible y descargas sin cifrar (2026-12-28)

| Contrato | Motivo | Prueba |
| --- | --- | --- |
| Una página solo puede pedir abrir otra aplicación si la navegación viene de una pulsación (`hasGesture`, que conserva las redirecciones). Sin ella se bloquea con el aviso de diálogo bloqueado | Un iframe publicitario o un temporizador repetía la pregunta tras cada respuesta y no dejaba usar el navegador. Una dirección escrita a mano que redirige a otra aplicación también se bloquea; desde un enlace sigue preguntando | `BrowserNavigationTest` |
| Tras denegar cámara, micrófono o ubicación, el mismo origen no vuelve a preguntar en esa pestaña hasta que el usuario carga una dirección o pulsa Recargar. Cuenta también la denegación de Android | La página podía pedirlo en bucle y el diálogo no se cierra con Atrás. Una recarga hecha por la propia página no borra la denegación. No se guarda en disco | `PagePermissionsTest` |
| La cápsula muestra el sitio (esquema, servidor y puerto) aparte de la ruta. Si no cabe pierde el principio, no el final, y se omite el usuario de `https://banco@otro.sitio` | Se recortaba por el final: un subdominio largo dejaba a la vista solo el nombre imitado. Al editar se ve la dirección completa | `CommandBarFocusTest` |
| Una descarga `http://` desde una página `https://` pide confirmación, con el foco en Cancelar | Ya se rechazaba una redirección de https a http porque el archivo puede cambiarse en tránsito, pero no un enlace directo. Las páginas `http://`, como un NAS, descargan igual que antes | `DownloadTransferTest`, `BrowserNavigationTest` |
| En incógnito el teclado recibe la petición de no aprender lo escrito, en páginas y en los campos del navegador, y Android 13+ no guarda la imagen de la ventana en Recientes | Ambos datos quedaban fuera del borrado de la sesión. El teclado puede ignorar la petición; antes de Android 13 la imagen sigue existiendo | Sin prueba automática: pendiente en dispositivo |

Revisado sin cambios: errores TLS siempre cancelados, Safe Browsing, acceso a archivos, contenido mixto y cookies de
terceros con los valores restrictivos de WebView, puente JavaScript de solo lectura, `intent:` sin componente ni
permisos de URI, nombres de descarga, firma y suma de las actualizaciones, acciones de CI fijadas por SHA y
receptores DIAL y DLNA frente a otras webs.

## Qué comprueba la CI y cuándo repite (2026-12-30)

Entre el 29 y el 30 de diciembre la CI quedó en rojo varias veces por el emulador o por GitHub y no por la
aplicación, y cada integración repetía en `master` las mismas pruebas que ya habían pasado en el PR.

| Contrato | Motivo | Prueba |
| --- | --- | --- |
| Los emuladores se ejecutan salvo en dos casos: el PR solo cambia documentos, o el commit de `master` tiene exactamente los mismos archivos que un PR integrado cuyo último `ci-gate` pasó. Si no se puede decidir, se ejecutan. La compilación y sus pruebas se ejecutan siempre | Repetir las mismas pruebas sobre los mismos archivos no comprueba nada nuevo y añade otra ocasión de fallo ajeno | `scripts/test-ci-scope.py` |
| `ci-gate` acepta emuladores omitidos solo si lo decidió el trabajo `scope` | Un trabajo omitido por otro motivo no cuenta como comprobado | Condición de `ci-gate` en `ci.yml` |
| Si el emulador deja de responder, se repite una vez el recorrido; si sigue sin responder o se pierde antes de dar un resultado, se arranca otro emulador una sola vez. Vale también para la publicación | El emulador de Android 16 se desconectó al arrancar y el de Android 9 tardó más de 25 s en borrar datos, en ambos casos sin abrir la aplicación | `scripts/test-emulator-faults.py` |
| Una comprobación incumplida, un cierre o un bloqueo de la aplicación nunca se repite. Lo repetido queda escrito en el registro (`repeated`) | Repetir hasta que pase ocultaría un fallo real | `scripts/test-emulator-faults.py` |

Límite: una aplicación que dejara sin respuesta al sistema entero, sin registrar cierre ni bloqueo, se repetiría
una vez antes de quedar en rojo.
