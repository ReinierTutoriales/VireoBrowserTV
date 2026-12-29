# VireoBrowserTV 3.1.16

Corrige fallos de la 3.1.15. No añade funciones.

- Vídeo: al guardar tramos por adelantado, las claves que usa el reproductor ya no se envían a otro servidor.
- Vídeo: la descarga por adelantado se detiene al cerrar el vídeo, al ocultar la página o en una pausa larga. Guarda la mitad que antes, para gastar menos datos y memoria.
- Vídeo: lo que el bloqueador impide pedir a la página tampoco se descarga por adelantado.
- Vídeo: la TV vuelve a su frecuencia normal si el vídeo siguiente es corto o se reproduce a otra velocidad. Antes podía conservar la del anterior.
- Bloqueador: una petición que coincide con el cambio de listas se comprueba con las reglas nuevas. Antes podía pasar sin filtrar.

Compatible con Android 7.0 o superior. El modo incógnito requiere Android 9 o superior.

# VireoBrowserTV 3.1.15

- Vídeo: a pantalla completa, la app deja de dibujar lo que la web mueve detrás del vídeo y gasta menos procesador.
- Vídeo: los reproductores HLS guardan por adelantado los siguientes tramos cuando el servidor lo permite, para aguantar mejor un servidor lento. También respetan el límite de calidad elegido en Ajustes.
- Vídeo: en vídeos de diez minutos o más a pantalla completa, la TV cambia a la frecuencia de la película si la admite (por ejemplo, 24 Hz). La pantalla puede quedar en negro uno o dos segundos. Se desactiva en Ajustes, en «Ajustar la pantalla a los fotogramas del vídeo».
- Mando: los botones de la cápsula, el menú y las teclas asignadas actúan sobre la pestaña que se ve seleccionada. En Android 16, cerrar un vídeo con Atrás vuelve a mostrar la cápsula.
- Pestañas: si una página cierra el motor web dos veces en menos de un minuto, deja de recargarse sola. Aparece un aviso para reintentar o volver a Inicio, y la dirección se conserva.
- Descargas: se espera a los servidores que tardan en responder, y una descarga de tamaño desconocido ya no aparece como guardada antes de terminar.
- Velocidad: la conexión con un sitio se abre cuando su acceso recibe el foco, antes de pulsar OK. Con WebView 151 o posterior y espacio libre suficiente, la caché web sube a 128 MB.
- Bloqueador: la lista principal de uBlock Origin vuelve a actualizarse; la 3.1.14 la rechazaba entera. Se añade la lista de rastreo de AdGuard y se corrigen reglas que rompían funciones de ABC y ESPN.
- Bloqueador: los avisos de clic que las páginas envían al pulsar un enlace ya no salen, y las webs tienen más difícil detectar el bloqueo.
- Seguridad: la dirección muestra siempre el sitio real, una web solo puede abrir otra aplicación después de una pulsación y las descargas sin cifrar desde páginas seguras piden confirmación.
- Permisos e incógnito: un permiso denegado se recuerda hasta recargar la página, la ubicación no se pregunta dos veces y el incógnito deja menos rastro en el teclado y en Recientes.

Tras actualizar, la caché de reglas del bloqueador se reconstruye una vez.

Compatible con Android 7.0 o superior. El modo incógnito requiere Android 9 o superior.

# VireoBrowserTV 3.1.14

- Interfaz: diseño nuevo al estilo de Google TV. El control con foco se ve claro con el texto oscuro, los botones y las pestañas son redondeados y todo crece un poco al enfocarlo.
- Inicio: tarjetas 16:9 con la inicial del sitio cuando no hay icono guardado. Historial y Descargas muestran su título.
- Mando: en Android 16, las pulsaciones cortas de Atrás ya funcionan.
- Pestañas: una pestaña recién abierta se guarda en cuanto carga su página.
- Bloqueador: se añaden las listas de AdGuard, incluida la de español y portugués, y la de privacidad de uBlock Origin. Se descargan aparte.
- Bloqueador: cada petición se clasifica mejor y se aplican reglas que antes no actuaban, entre ellas las de ventanas emergentes de webs de vídeo y las de reproductores incrustados.
- Bloqueador: las webs lo detectan con más dificultad. Las respuestas a lo bloqueado se parecen a las reales y las páginas ya no ven nombres internos del navegador.
- YouTube: también se aplican las reglas de las listas, que se actualizan sin instalar otra versión. Se pueden desactivar en Ajustes.

Tras actualizar, la caché de reglas del bloqueador se reconstruye una vez.

Compatible con Android 7.0 o superior. El modo incógnito requiere Android 9 o superior.

# VireoBrowserTV 3.1.13

**Primera versión con el identificador nuevo.** Android la instala como una aplicación distinta. La versión 3.1.12 y las anteriores (VireoLumaTV) no se actualizan solas a esta, y sus favoritos, historial, pestañas y sesiones no pasan a la nueva. Instala este APK y, cuando ya no necesites los datos de la anterior, desinstálala.

- Marca: logotipo nuevo y nombre VireoBrowserTV en la aplicación, el banner, los iconos y los nombres de los APK.
- Descargas: las que quedan interrumpidas aparecen como fallidas y se pueden cancelar mientras conectan.
- Bloqueador: se mantiene oculta la publicidad cuando la página cambia sus hojas de estilo, y el navegador deja menos rastros visibles para los detectores.
- Ventanas emergentes: se muestran las que escribe la propia página y se espera a las que tardan en cargar.
- Enviar desde el teléfono: la vinculación se conserva ante fallos de red y las órdenes solo actúan sobre la pestaña del envío.
- DLNA: se muestran las fotos con redirección, se respeta una pausa recibida mientras carga el vídeo y se rechazan valores ilegibles de volumen y posición.
- Mando: al borrar un elemento de una lista, el foco pasa al vecino.

Compatible con Android 7.0 o superior. El modo incógnito requiere Android 9 o superior.

# VireoBrowserTV 3.1.12

- Marca: el banner de Android TV, los iconos y Acerca de usan el logotipo unificado.
- Bloqueador: la página que abre una ventana sigue filtrada cuando queda detrás. Antes podía cambiar su propia pestaña por un anuncio.
- Bloqueador: las imágenes bloqueadas cargan vacías, sin el error que algunas webs usan para detectar un bloqueador.
- Bloqueador: actualizado a adblock-rust 0.14.0, con un solo motor para la red y las ventanas emergentes. Tras actualizar, la caché de reglas se reconstruye una vez.
- Navegación: la tira selecciona la pestaña que se muestra al abrir un enlace externo o una ventana. Al arrancar con el Inicio guardado, la cápsula se abre con foco.
- Favoritos se abre con el foco en un botón. El Historial vacío muestra un aviso y desactiva Borrar.
- Se retira código sin uso y Cast y DLNA comparten el mismo servidor de red local.

Compatible con Android 7.0 o superior. El modo incógnito requiere Android 9 o superior.

# VireoBrowserTV 3.1.11

- Marca: el banner de Android TV iguala el tamaño visible de VireoPlayTV y conserva las tres líneas originales sobre un fondo opaco completo.
- Ajustes: la pestaña General permite saltar a Navegación, Protección, Vídeo, Mando y Avanzado. En pantallas anchas un índice lateral se maneja con OK y las flechas; en pantallas pequeñas y con texto grande se conserva una columna. Los controles compactos del puntero muestran el valor bajo el título.

Compatible con Android 7.0 o superior. El modo incógnito requiere Android 9 o superior.

# VireoBrowserTV 3.1.10

- Marca: el logotipo, el banner de Android TV y los iconos del lanzador usan el emblema vectorial con las proporciones aprobadas. El banner conserva las esquinas transparentes.
- Bloqueador: actualizado a adblock-rust 0.13.11. Las reglas guardadas se cargan sin retener una copia completa del archivo durante la restauración. Tras actualizar, la caché de reglas se reconstruye una vez.
- Se actualizan seis archivos de las listas incluidas de EasyList y uAssets.

Compatible con Android 7.0 o superior. El modo incógnito requiere Android 9 o superior.

# VireoBrowserTV 3.1.9

- Actualizado el motor del bloqueador a adblock-rust 0.13.9 y las listas incluidas de EasyList y uBlock Origin. Se corrige la detección de dominios con coincidencias parciales anteriores.
- Reforzada la comprobación de integridad de las listas incluidas.
- Integradas las correcciones de Cast, autenticación, avisos de Android TV, idiomas, recursos y carga del motor Rust.

Compatible con Android 7.0 o superior. El modo incógnito requiere Android 9 o superior.

# VireoBrowserTV 3.1.8

- Bloqueador: Quick fixes se reintenta sin adelantar la descarga completa. Si las reglas activas no cambiaron, el navegador evita releer y recompilar las otras listas.
- Ajustes: cambiar el bloqueador no interrumpe el uso del mando. La opción de recargar aparece al salir solo si quedó un cambio pendiente en la página.
- Certificados: el navegador rechaza los certificados no válidos. Si no hay historial, «Volver» abre el Inicio local.
- Navegación y descargas: se conserva el foco al actualizar los datos de otra pestaña, y las descargas incompletas tienen reintentos acotados.

Compatible con Android 7.0 o superior. El modo incógnito requiere Android 9 o superior.

# VireoBrowserTV 3.1.7

- El banner del lanzador de Android TV rellena el lienzo de 640 × 360 px con fondo negro opaco para evitar el borde gris alrededor de los márgenes. Los iconos internos y el logotipo de Acerca de conservan su transparencia.

Compatible con Android 7.0 o superior. El modo incógnito requiere Android 9 o superior. Instala el APK de tu arquitectura sobre la versión existente para conservar los datos.

# VireoBrowserTV 3.1.6

- El banner de Android TV y el logo de Acerca de conservan las esquinas transparentes. El logo de Acerca de también tiene mayor resolución.
- Los controles muestran cuándo se pulsa un botón del mando. Al abrir el menú del puntero con una pulsación larga, soltar el botón evita que se active una opción por accidente.
- El botón A permite confirmar acciones en los diálogos y el menú del puntero. Los enlaces largos ocupan hasta dos líneas en el título del menú.
- Los ajustes mejoran el contraste del texto secundario y adaptan los controles deslizantes a los idiomas que se leen de derecha a izquierda.
- El bloqueador reconoce las solicitudes de seguimiento de clics para aplicar las reglas `$ping`. Se actualizan las siete listas incluidas para el primer inicio sin conexión.

Compatible con Android 7.0 o superior. El modo incógnito requiere Android 9 o superior. Instala el APK de tu arquitectura sobre la versión existente para conservar los datos.

# VireoBrowserTV 3.1.5

Actualiza dependencias y herramientas de compilación a sus últimas versiones estables.

- crate adblock: 0.13.6 -> 0.13.7
- GitHub Action gradle/actions: v6.4.1 -> v6.5.0
- Gradle wrapper: 9.9.3 -> 9.9.4

Compatible con Android 7.0 o superior. El modo incógnito requiere Android 9 o superior. Instala el APK de tu arquitectura sobre la versión existente para conservar los datos.

# VireoBrowserTV 3.1.4

Actualiza dependencias y herramientas de compilación a sus últimas versiones estables.

- crate serde_json: 1.0.154 -> 1.0.157

Compatible con Android 7.0 o superior. El modo incógnito requiere Android 9 o superior. Instala el APK de tu arquitectura sobre la versión existente para conservar los datos.

# VireoBrowserTV 3.1.2

- Al volver con el mando desde una página web, el historial vuelve a cargar Inicio aunque WebView todavía muestre la dirección anterior.
- El acceso de YouTube incluye su icono en la aplicación. Inicio también recupera iconos de favoritos guardados con el nombre de dominio anterior.

# VireoBrowserTV 3.1.1

Corrige la dirección que muestra la cápsula en Inicio y facilita que los accesos guardados obtengan sus iconos.

- La cápsula muestra «Inicio». Al editar desde esa pantalla, el campo empieza vacío.
- Los favoritos y accesos buscan su icono al guardarlos. Abrir un acceso antiguo permite recuperar un icono que aún faltaba. Mostrar Inicio recupera los iconos guardados sin iniciar descargas.
- El bloqueador combina los recursos de reemplazo de sus conjuntos de reglas y respeta las prioridades y excepciones. La caché anterior se reconstruye desde las listas guardadas.
- Se afinó la presentación del foco en los controles de TV y se actualizaron el logotipo y los iconos de la aplicación.

Compatible con Android 7.0 o superior. El modo incógnito requiere Android 9 o superior. Instala el APK de tu arquitectura sobre la versión existente para conservar los datos.

# VireoBrowserTV 3.1.0

Recupera los iconos guardados en Inicio, reduce trabajo repetido del bloqueador y mejora la carga de imágenes DLNA.

- Inicio recupera los iconos guardados en disco después de reiniciar, incluso sin conexión. Abrir Inicio no inicia descargas de iconos.
- Favoritos resuelve los iconos relativos desde la dirección final de la página tras una redirección. Los iconos guardados con claves de host antiguas siguen disponibles.
- El bloqueador reutiliza los resultados cosméticos al navegar entre fragmentos de una misma página. Conserva las reglas y excepciones de ventanas emergentes que usan expresiones regulares.
- El reproductor DLNA mantiene la pantalla encendida. Las imágenes admiten hasta cinco redirecciones HTTP(S) y la descarga se limita a 8 MiB.
- Historial y Descargas reutilizan las etiquetas de fecha y hora en sus listas.

Compatible con Android 7.0 o superior. El modo incógnito requiere Android 9 o superior. Instala el APK de tu arquitectura sobre la versión existente para conservar los datos.

# VireoBrowserTV 3.0.16

Mejora la navegación con mando y corrige problemas en las descargas y el modo incógnito.

- Si solicitas el foco para una pestaña que aún no aparece, el navegador conserva la solicitud y enfoca la pestaña cuando está disponible.
- Los diálogos leen el texto actual al confirmar y ocultan las contraseñas con el campo seguro de Compose. Al editar, se descarta el mensaje de validación anterior.
- En Android 11 o posterior, una descarga se marca como completada solo cuando Android publica el archivo.
- La limpieza de datos de incógnito respeta el perfil privado activo.
- El bloqueador evita lecturas y temporizadores redundantes al procesar cambios cosméticos de las páginas.

Compatible con Android 7.0 o superior. El modo incógnito requiere Android 9 o superior. Instala el APK de tu arquitectura sobre la versión existente para conservar los datos.

# VireoBrowserTV 3.0.15

Actualiza el bloqueador de anuncios y renueva las siete listas de filtros incluidas para el primer arranque sin conexión.

- El motor actualizado conserva la prioridad de las redirecciones y reconstruye la caché antigua a partir de los filtros guardados.
- Se actualizaron las herramientas de compilación y las bibliotecas Android. Las pruebas de navegación con mando usan el modo teclado de Compose.
- Las compilaciones de depuración usan un identificador propio para poder instalarse junto a la versión publicada.

Compatible con Android 7.0 o superior. El modo incógnito requiere Android 9 o superior. Instala el APK de tu arquitectura sobre la versión existente para conservar los datos.

# VireoBrowserTV 3.0.14

Refuerza el receptor de envíos desde el teléfono.

## Seguridad

- Una página web abierta en un navegador de tu red podía emparejarse con el TV y enviarle vídeos de YouTube. Ahora el TV solo acepta envíos de las apps del teléfono y de las páginas de YouTube, y rechaza los demás.
- YouTube y YouTube Music siguen enviando como antes. El receptor DLNA ya estaba protegido y no cambia.

## Validación e instalación

Las comprobaciones automatizadas cubren pruebas, lint, APK de distribución, conservación de datos al actualizar y arranque en Android API 24, 28, 34 y 37. La prueba de arranque en Android 7 ya no falla cuando la app de Mensajes del emulador se cierra sola.

Compatible con Android 7.0 o superior. El modo incógnito requiere Android 9 o superior. Instala el APK de tu arquitectura sobre la versión existente para conservar los datos.

# VireoBrowserTV 3.0.13

Lo que envías desde el teléfono empieza a sonar sin tocar el mando.

## Enviar desde el teléfono

- Al enviar una canción o un vídeo, o al pasar de pista desde el teléfono, YouTube arrancaba en pausa o silenciado, y había que activar el sonido en cada tema. La pestaña que abre el envío ya puede reproducir con sonido por sí sola, y el TV quita el silencio si YouTube arranca silenciado.
- Las demás pestañas siguen la opción «Permitir que las páginas reproduzcan vídeo y sonido solas».
- Si silencias o pausas desde el teléfono, el TV lo respeta.
- Cada envío abría una pestaña nueva, porque YouTube en Android se abre como `m.youtube.com` y el TV no reconocía esa pestaña. Ahora todos los envíos usan la misma pestaña: la del último envío, la actual si es de YouTube o YouTube Music, u otra de YouTube ya abierta. Solo se abre una nueva si no hay ninguna.

## Validación e instalación

Las comprobaciones automatizadas cubren pruebas, lint, APK de distribución, conservación de datos al actualizar y arranque en Android API 24, 28, 34 y 37. Falta la validación física del sonido con un iPhone real.

Compatible con Android 7.0 o superior. El modo incógnito requiere Android 9 o superior. Instala el APK de tu arquitectura sobre la versión existente para conservar los datos.

# VireoBrowserTV 3.0.12

El receptor de YouTube y YouTube Music está reescrito como port del protocolo de yt-cast-receiver, un receptor de código abierto que funciona con las dos apps.

## Enviar desde el teléfono

- En la 3.0.11 el iPhone se conectaba al TV pero no recibía las respuestas que espera (qué suena, en qué estado está, si hay pista anterior o siguiente), y el envío no llegaba a reproducirse. Ahora el TV contesta a cada pregunta del teléfono igual que la referencia.
- Los parámetros de la sesión y las respuestas DIAL son los que usa la referencia.
- Las sesiones de YouTube y de YouTube Music siguen abiertas a la vez. Lo enviado desde YouTube Music se abre en `music.youtube.com` con tu sesión iniciada, y lo enviado desde YouTube, en `www.youtube.com`.
- Desde el teléfono se puede pausar, reanudar, saltar a otra posición, pasar de pista y cambiar el volumen. Si la página pasa sola a otra canción, el teléfono lo ve.
- Si el teléfono se desconecta, lo que suena en el TV sigue reproduciéndose.

## Validación e instalación

Las comprobaciones automatizadas cubren pruebas, lint, APK de distribución, conservación de datos al actualizar y arranque en Android API 24, 28, 34 y 37. El código del receptor se probó contra el servidor de YouTube con un teléfono simulado, para YouTube y para YouTube Music: emparejamiento, conexión, respuestas del TV y reproducción. Falta la validación física con un iPhone real.

Compatible con Android 7.0 o superior. El modo incógnito requiere Android 9 o superior. Instala el APK de tu arquitectura sobre la versión existente para conservar los datos.

# VireoBrowserTV 3.0.11

Rehace la recepción desde YouTube y YouTube Music siguiendo el protocolo de un receptor que ya funciona con las dos apps.

## Enviar desde el teléfono

- En la 3.0.10 el TV aparecía en YouTube Music, pero al elegirlo no se abría nada. El TV le pasaba al teléfono su identificador de pantalla, y el teléfono se conectaba directamente sin decir si venía de YouTube o de YouTube Music. Ahora el TV ya no lo comparte, y el teléfono siempre avisa de qué app envía.
- El TV mantiene abiertas a la vez una sesión para YouTube y otra para YouTube Music. Cada envío entra por la sesión de su app; lo que llega desde YouTube Music se abre en `music.youtube.com` con tu sesión iniciada.

## Validación e instalación

Las comprobaciones automatizadas cubren pruebas, lint, APK de distribución, conservación de datos al actualizar y arranque en Android API 24, 28, 34 y 37. El recorrido completo (registro de las dos sesiones, emparejamiento por código y envío desde cada app) se reprodujo contra el servidor de YouTube simulando el TV y el teléfono. Falta la validación física con un iPhone real.

Compatible con Android 7.0 o superior. El modo incógnito requiere Android 9 o superior. Instala el APK de tu arquitectura sobre la versión existente para conservar los datos.

# VireoBrowserTV 3.0.10

Corrige el envío desde YouTube Music al TV.

## Enviar desde el teléfono

- En la 3.0.9, el TV aparecía en la lista de YouTube Music, pero al elegirlo no llegaba nada: el servidor de YouTube rechazaba la conexión porque el TV se registraba siempre como YouTube y no como YouTube Music. Ahora el TV se registra con la app que envía, así que lo enviado desde YouTube Music se abre en `music.youtube.com` con tu sesión iniciada.
- Se puede pasar de YouTube Music a YouTube, y al revés, sin salir del navegador.
- El emparejamiento termina antes de que el TV confirme al teléfono, y el cambio entre las dos apps ya no espera varios segundos a reconectar.

## Validación e instalación

Las comprobaciones automatizadas cubren pruebas, lint, APK de distribución, conservación de datos al actualizar y arranque en Android API 24, 28, 34 y 37. El rechazo y la corrección se reprodujeron contra el servidor de YouTube simulando el TV y el teléfono. Falta la validación física con un iPhone real.

Compatible con Android 7.0 o superior. El modo incógnito requiere Android 9 o superior. Instala el APK de tu arquitectura sobre la versión existente para conservar los datos.

# VireoBrowserTV 3.0.9

El TV puede recibir lo que envíes desde YouTube, YouTube Music o una app DLNA del teléfono. Las dos funciones vienen desactivadas.

## Enviar desde el teléfono

- **YouTube y YouTube Music (Beta):** al activarlo en Ajustes > General, el TV aparece en la lista de dispositivos para enviar de YouTube y YouTube Music cuando el teléfono está en la misma red Wi-Fi. El vídeo o la canción se abre en una pestaña de `youtube.com` o `music.youtube.com`, con la sesión que tengas iniciada en el navegador. Desde el teléfono se puede pausar, reanudar, buscar una posición y pasar a la pista siguiente o anterior.
- **Receptor DLNA / UPnP:** al activarlo, las apps DLNA del teléfono o del ordenador pueden enviar vídeo, audio o fotos al TV. Se reproducen a pantalla completa y se controlan con el mando o desde la app que los envió.
- Solo funcionan con la app abierta en primer plano. En Android 17, el sistema pide el permiso de red local al activarlas.

## Compilaciones de prueba

- Los APK de depuración que genera CI se instalan como `com.reiniertutoriales.vireobrowsertv.test`, junto a la app oficial y sin sustituirla, así que instalarlos ya no borra las sesiones de la versión normal.

## Validación e instalación

Las comprobaciones automatizadas cubren pruebas, lint, APK de distribución, conservación de datos al actualizar y arranque en Android API 24, 28, 34 y 37. La recepción desde YouTube, YouTube Music y DLNA está pendiente de validación física con un teléfono real.

Compatible con Android 7.0 o superior. El modo incógnito requiere Android 9 o superior. Instala el APK de tu arquitectura sobre la versión existente para conservar los datos.

# VireoBrowserTV 3.0.8

Descargas y actualización de listas más resistentes a fallos del servidor.

## Descargas

- Si el servidor responde 429 (demasiadas peticiones) o 502, la descarga espera lo que indique `Retry-After` y lo vuelve a intentar, en lugar de fallar al primer error.

## Bloqueador

- Si la dirección principal de una sublista incluida no responde, se prueban los mirrors de la lista.
- Cuando una actualización falla, se usa la lista que ya estaba en caché sin volver a leerla del disco.
- En YouTube, el script contra anuncios ya no se ejecuta dos veces en la misma página.

## Rendimiento interno

- Los scripts que se inyectan en las páginas se leen y compactan una vez por proceso, no una vez por pestaña. No se ha medido el efecto en un TV.

## Validación e instalación

Las comprobaciones automatizadas cubren pruebas, lint, APK de distribución, conservación de datos al actualizar y arranque en Android API 24, 28, 34 y 37, además de recorridos con el mando mediante Macrobenchmark. Estas comprobaciones no cuantifican una mejora de rendimiento en un TV físico.

Compatible con Android 7.0 o superior. El modo incógnito requiere Android 9 o superior. Instala el APK de tu arquitectura sobre la versión existente para conservar los datos.
