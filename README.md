# RecopilaVideos

Aplicación Android para **recopilar, organizar y alojar vídeos en un canal privado de YouTube**.

Comparte un vídeo desde YouTube, Instagram, TikTok o X, clasifícalo con categorías, subcategorías y hashtags y, cuando dispongas legítimamente del archivo, RecopilaVideos lo sube automáticamente a tu canal de YouTube **siempre como privado**. YouTube actúa como almacén central de tu videoteca y RecopilaVideos es la interfaz desde la que la gestionas.

- **Repositorio:** https://github.com/JoseBueno89/RecopilaVideos
- **Descarga de la APK:** [Releases › v1.0.0](https://github.com/JoseBueno89/RecopilaVideos/releases/tag/v1.0.0)

---

## Índice

1. [Funcionalidades](#funcionalidades)
2. [Tecnologías](#tecnologías)
3. [Requisitos](#requisitos)
4. [Instalación](#instalación)
5. [Configuración de Google Cloud, OAuth y YouTube Data API](#configuración-de-google-cloud-oauth-y-youtube-data-api)
6. [Conexión del canal](#conexión-del-canal)
7. [Funcionamiento de las subidas](#funcionamiento-de-las-subidas)
8. [Incorporación de vídeos y obtención del archivo](#incorporación-de-vídeos-y-obtención-del-archivo)
9. [Reproducción](#reproducción)
10. [Copias de seguridad](#copias-de-seguridad)
11. [Almacenamiento](#almacenamiento)
12. [Seguridad y privacidad](#seguridad-y-privacidad)
13. [Compilación](#compilación)
14. [Limitaciones conocidas](#limitaciones-conocidas)

---

## Funcionalidades

- **Asistente de configuración inicial**: conexión con Google (OAuth 2.0), selección del canal de YouTube obtenido mediante la API (con su identificador real), pantalla de confirmación y guardado cifrado.
- **Recepción desde el menú Compartir de Android**: enlaces de YouTube, Instagram, TikTok y X, y archivos de vídeo compartidos desde otras apps (uno o varios).
- **Análisis de enlaces**: detección de plataforma, validación, normalización (para evitar duplicados), título y miniatura automáticos cuando la plataforma los ofrece públicamente.
- **Vincular vídeos que ya están en tu canal**: al añadir un vídeo puedes elegirlo de la lista de vídeos subidos a tu canal de YouTube (con buscador), sin volver a subirlo. Su visibilidad no se modifica.
- **Importación de archivos** con Android Photo Picker o con el selector de archivos (Storage Access Framework). Se trabaja siempre sobre una copia: el original nunca se modifica ni se elimina.
- **Subida automática a YouTube** con `videos.insert`, **subida reanudable**, `privacyStatus = private` obligatorio y comprobación posterior de privacidad, canal y procesamiento.
- **Cola de subidas** con miniatura, porcentaje, velocidad, estado y errores; pausar, reanudar y reintentar.
- **Miniaturas**: automática (oEmbed/Open Graph o fotograma del vídeo), desde la galería, copia local y envío a YouTube con `thumbnails.set` cuando el canal lo permite.
- **Biblioteca** en cuadrícula o lista, ordenación alfabética o por fecha y filtros combinables por categoría, subcategoría, plataforma, estado de subida, hashtags y favoritos.
- **Categorías** iniciales por oficio (Carpintería, Electricidad, Pladur, Pintura, Alicatado y Soldadura), con posibilidad de crear, renombrar y eliminar categorías y subcategorías y elegir la categoría de YouTube asociada. Además se puede filtrar por plataforma y por estado de subida.
- **Miniaturas con recorte**: si la imagen elegida no es 16:9 o supera 1280×720, un editor permite encuadrarla (mover y ampliar) antes de guardarla.
- **Hashtags**: crear, reutilizar, editar (fusionando si ya existe), eliminar y búsqueda combinada de varios.
- **Favoritos** con sección propia, modificables desde cualquier pantalla.
- **Reproducción** del vídeo privado en la app oficial de YouTube con tu cuenta.
- **Copias de seguridad JSON**: exportar, importar, copias internas y recuperación, sin duplicados y sin credenciales.
- **Exportar enlaces sin vídeo (CSV)**: lista en CSV (compatible con Excel) de los vídeos que solo tienen el enlace guardado, para descargarlos en el PC y después importarlos.
- **Gestión del almacenamiento**: espacio ocupado y limpieza de copias temporales ya confirmadas en YouTube.
- **Material Design 3** con colores de marca (carmesí y azul marino sobre fondos cálidos), modo claro/oscuro, interfaz completamente en español y navegación adaptativa (barra inferior en móvil, rail lateral en tabletas).
- **Funciona sin conexión** para consultar y organizar la biblioteca.

## Tecnologías

| Área | Tecnología |
|---|---|
| Lenguaje | Kotlin 2.1 |
| Interfaz | Jetpack Compose, Material 3, Navigation Compose, navegación adaptativa |
| Arquitectura | MVVM (ViewModel + StateFlow), repositorio, inyección manual de dependencias |
| Base de datos | Room (SQLite) |
| Segundo plano | WorkManager (servicio en primer plano de tipo `dataSync` para subidas largas) |
| Autenticación | Google Identity Services `AuthorizationClient` (OAuth 2.0 en Android) |
| API | YouTube Data API v3 (REST sobre OkHttp) |
| Imágenes | Coil |
| Serialización | kotlinx.serialization |
| Selección de archivos | Android Photo Picker, Storage Access Framework |
| Seguridad | Android Keystore (AES-256-GCM) |
| Pruebas | JUnit 4, MockWebServer, kotlinx-coroutines-test |

Todas las dependencias son gratuitas y de código abierto (o los servicios de Google Play).

## Requisitos

- Android 8.0 (API 26) o superior con **Google Play Services**.
- Una cuenta de Google con un **canal de YouTube**.
- Un proyecto de **Google Cloud** propio con YouTube Data API v3 habilitada y un cliente OAuth de tipo Android (gratuito; instrucciones abajo).

## Instalación

1. Descarga `RecopilaVideos.apk` desde [Releases](https://github.com/JoseBueno89/RecopilaVideos/releases/tag/v1.0.0).
2. En el teléfono, permite la instalación desde el navegador o el gestor de archivos que uses (*Ajustes › Aplicaciones › Acceso especial › Instalar aplicaciones desconocidas*).
3. Abre la APK e instálala.
4. Configura Google Cloud (siguiente apartado) **antes** de pulsar «Conectar con Google».

> La APK está firmada con un certificado propio. Su huella SHA-1 es la que debe figurar en el cliente OAuth:
> `7F:3B:07:7D:FF:36:64:DD:0B:FF:7B:95:C3:26:02:D1:43:3B:23:5E`
> La app también la muestra en *Ajustes › Configuración de Google Cloud*.

## Configuración de Google Cloud, OAuth y YouTube Data API

RecopilaVideos **no incluye credenciales en el código ni en la APK**. En Android, Google identifica la app por su **nombre de paquete + huella SHA-1 del certificado de firma**, así que no hace falta ningún secreto de cliente. Cada usuario usa su propio proyecto de Google Cloud.

La guía detallada paso a paso está en [docs/CONFIGURACION_GOOGLE_CLOUD.md](docs/CONFIGURACION_GOOGLE_CLOUD.md). Resumen:

1. **Crea un proyecto** en <https://console.cloud.google.com/> (por ejemplo, «RecopilaVideos»).
2. **Habilita YouTube Data API v3**: *APIs y servicios › Biblioteca › YouTube Data API v3 › Habilitar*.
3. **Configura la pantalla de consentimiento OAuth** (*Google Auth Platform*):
   - *Branding*: nombre de la app y correo de asistencia.
   - *Audience* (Público): tipo **Externo**; mientras esté en modo **Prueba**, añade tu cuenta de Gmail en **Usuarios de prueba**.
   - *Data access* (Acceso a datos): añade los ámbitos
     `https://www.googleapis.com/auth/youtube.upload`,
     `https://www.googleapis.com/auth/youtube.readonly` y
     `https://www.googleapis.com/auth/userinfo.email`.
4. **Crea el cliente OAuth** (*Clients › Create client*): tipo **Android**, paquete `com.recopilavideos.app` y la SHA-1 anterior. No hay que copiar el ID de cliente en la app.

### Por qué estos permisos

| Ámbito | Para qué se usa |
|---|---|
| `youtube.upload` | Subir vídeos (`videos.insert`) y establecer miniaturas (`thumbnails.set`). |
| `youtube.readonly` | Listar tus canales (`channels.list`) y comprobar privacidad, canal y procesamiento de los vídeos subidos (`videos.list`). `youtube.upload` no permite estas consultas. |
| `userinfo.email` | Mostrar qué cuenta está conectada. |

### Cuotas

YouTube Data API v3 tiene una cuota diaria por proyecto (10.000 unidades por defecto). Según la documentación de Google, `videos.insert` consume alrededor de 1.600 unidades, por lo que la cuota por defecto permite unas 6 subidas al día; las consultas cuestan 1 unidad y `thumbnails.set` 50. Si se agota, la app marca el vídeo con «Error de subida» explicando el motivo y conserva la sesión para reintentar más tarde (la cuota se renueva a medianoche, hora del Pacífico). Puedes pedir más cuota a Google desde la consola.

## Conexión del canal

1. Al abrir la app por primera vez aparece el **asistente**: *«Bienvenido a RecopilaVideos. Conecta tu cuenta de Google para almacenar tus vídeos en tu canal privado de YouTube»*.
2. **CONECTAR CON GOOGLE** abre la autorización oficial de Google; eliges la cuenta y concedes los permisos.
3. La app consulta con `channels.list(mine=true)` los canales de la cuenta y muestra **nombre, imagen e identificador**. El canal se identifica por su ID real, nunca por un nombre escrito a mano.
4. La confirmación muestra cuenta, canal, ID del canal, estado de conexión verificado y permisos concedidos. **FINALIZAR CONFIGURACIÓN** guarda la configuración cifrada.

En **Ajustes** puedes consultar la cuenta y el canal, **comprobar la conexión**, **volver a autorizar**, **cambiar de canal** (eligiendo otra cuenta de Google) y **desconectar** (revoca el acceso en Google y borra la configuración local).

Si se revocan los permisos (por ejemplo desde <https://myaccount.google.com/permissions>) o caduca la autorización, la app lo detecta, marca los vídeos afectados como «Requiere autorización», muestra una notificación y, al volver a autorizar, reanuda automáticamente lo pendiente.

## Funcionamiento de las subidas

1. Cuando un vídeo tiene archivo (importado o descargado de un enlace directo autorizado) y la subida automática está activada, se programa un trabajo de WorkManager **único por vídeo**, de modo que nunca puede haber dos subidas simultáneas del mismo vídeo.
2. Antes de subir se comprueba que la cuenta autorizada da acceso al **canal seleccionado**.
3. Se calcula una **huella del archivo** (SHA-256 de tamaño + primer y último MiB): si ese mismo archivo ya está en YouTube desde otra ficha, se reutiliza el vídeo existente en lugar de subirlo otra vez.
4. Se crea una **sesión de subida reanudable** de `videos.insert` con estos metadatos:
   - **Título**: el obtenido automáticamente o el que hayas escrito (máx. 100 caracteres).
   - **Descripción**: plataforma original, enlace original, categoría, subcategoría, hashtags y fecha de incorporación. Sin datos privados.
   - **Etiquetas**: los hashtags.
   - **Categoría de YouTube**: la configurada en la categoría (por defecto 26, «Consejos y estilo»).
   - **Privacidad**: `private` (siempre; no existe opción para cambiarlo).
5. La URI de la sesión se guarda en la base de datos **antes de enviar ningún byte**. Si la conexión se corta, la app pregunta a YouTube cuántos bytes ha recibido y continúa desde ahí; si la subida ya había terminado, recupera el vídeo sin reenviarlo.
6. El archivo se envía en fragmentos de 8 MiB con progreso, porcentaje y velocidad visibles en la notificación y en *Subidas*.
7. Al terminar se guardan el **ID**, la **URL**, el **canal** y la **privacidad**. Si YouTube devolviera una privacidad distinta de `private`, se muestra una alerta.
8. Un trabajo de verificación consulta periódicamente `videos.list` hasta que YouTube termina de procesar el vídeo y comprueba de nuevo canal y privacidad.

Estados: *Pendiente de importación, Preparando vídeo, Pendiente de subida, Subiendo a YouTube, Procesando en YouTube, Subido correctamente, Error de subida, Requiere autorización.*

> Google restringe a modo privado todos los vídeos subidos desde proyectos de API no auditados creados después de julio de 2020. Como RecopilaVideos solo sube vídeos privados, esto no le afecta.

## Incorporación de vídeos y obtención del archivo

Al recibir una URL, la app detecta la plataforma, la valida y obtiene título y miniatura mediante mecanismos públicos y oficiales (oEmbed de YouTube y TikTok, oEmbed de X y etiquetas Open Graph). Después indica si existe un método **autorizado** para obtener el archivo:

| Plataforma | ¿Descarga automática? | Qué hacer |
|---|---|---|
| YouTube | No: la API oficial no ofrece descargas | Si el vídeo es tuyo, descárgalo desde YouTube Studio e impórtalo. |
| Instagram | No: la API oficial no permite descargar contenido de otras cuentas | Guarda tus propias publicaciones (o las autorizadas) e impórtalas. |
| TikTok | No: no hay API pública de descarga | Usa «Guardar vídeo» si el autor lo permite e impórtalo. |
| X | No: la API no permite descargar vídeos de terceros | Recupera tus propios vídeos e impórtalos. |
| Enlace directo a un archivo de vídeo público | Sí | La app comprueba con una petición `HEAD` que es `video/*` y accesible sin autenticación. |

RecopilaVideos **no** intenta saltarse DRM, restricciones de acceso, autenticación ni otras protecciones, y no usa servicios de descarga de terceros. Si no es posible obtener el archivo, **no simula ninguna descarga**: guarda el enlace, muestra el motivo y te deja importar el archivo manualmente cuando lo tengas.

## Reproducción

Los vídeos privados solo los puede ver la cuenta propietaria y no se pueden reproducir de forma fiable en un reproductor web integrado. Por eso, **Reproducir** abre el vídeo en la **app oficial de YouTube** (con tu cuenta y pantalla completa) o, si no está instalada, en el navegador. Al volver regresas a la ficha del vídeo con sus categorías. Mientras YouTube procesa el vídeo, la ficha lo indica. Si aún existe la copia local, también puedes verla con «Ver copia local».

## Copias de seguridad

En *Ajustes › Copias de seguridad*:

- **Exportar biblioteca** a un archivo JSON (donde elijas).
- **Importar biblioteca** desde un JSON.
- **Crear copia de seguridad** dentro del teléfono, **recuperarla**, **compartirla** o eliminarla.

La copia contiene vídeos, enlaces originales, enlaces e identificadores de YouTube, canal, privacidad, categorías, subcategorías, hashtags y favoritos. **No contiene tokens OAuth, cuentas ni credenciales**, ni los archivos de vídeo. Al importar se evitan duplicados usando el **ID de YouTube** y la **URL original**; si un vídeo ya existe, se combinan los datos que falten.

## Almacenamiento

*Ajustes › Almacenamiento* muestra el espacio ocupado por las copias temporales, las miniaturas, las copias de seguridad y la base de datos. Puedes eliminar las copias temporales de los vídeos que YouTube ya ha confirmado como procesados (manualmente, o automáticamente activando «Liberar espacio automáticamente»). **Nunca se elimina un archivo original del teléfono**: la app solo borra archivos de su carpeta privada.

## Seguridad y privacidad

- Permisos de Android mínimos: Internet, estado de red, notificaciones, servicio en primer plano de sincronización de datos y solicitud de instalación de paquetes (solo para instalar las actualizaciones que tú aceptes). WorkManager añade `WAKE_LOCK` y `RECEIVE_BOOT_COMPLETED` para reanudar subidas tras reinicios. **No se piden permisos de almacenamiento.**
- No se guardan contraseñas. Los tokens de acceso los emite y renueva Google Play Services bajo demanda; la app no almacena tokens de actualización ni secretos de cliente.
- La configuración (cuenta, canal, permisos) se cifra con AES-256-GCM y una clave no exportable del Android Keystore.
- Copia de seguridad automática de Android desactivada; las copias de la biblioteca nunca incluyen credenciales.
- Los vídeos no se comparten con terceros. Todas las subidas son privadas y se verifican.

## Actualizaciones automáticas

RecopilaVideos comprueba al abrirse, y una vez al día, si hay una versión más reciente publicada en las [Releases de este repositorio](https://github.com/JoseBueno89/RecopilaVideos/releases). Si la hay, muestra las novedades y ofrece **Actualizar ahora**: descarga la APK, verifica que está firmada con la misma clave que la app instalada y abre el instalador de Android. Los datos se conservan. También puedes buscar actualizaciones en *Ajustes › Actualizaciones*.

Descarga directa de la última versión: <https://github.com/JoseBueno89/RecopilaVideos/releases/latest/download/RecopilaVideos.apk>

Cómo publicar una nueva versión: [docs/PUBLICAR_VERSION.md](docs/PUBLICAR_VERSION.md).

## Compilación

Requisitos: JDK 17 y Android SDK (plataforma 35). No hace falta Android Studio.

```bash
# Pruebas unitarias
./gradlew testDebugUnitTest

# APK de depuración
./gradlew assembleDebug

# APK de release firmada (requiere signing/keystore.properties, ver docs/FIRMA_Y_ACTUALIZACIONES.md)
./gradlew assembleRelease
```

En Windows usa `gradlew.bat`. Si el proyecto está en una carpeta sincronizada (OneDrive), puedes definir la variable de entorno `RECOPILA_BUILD_DIR` para generar los archivos de compilación fuera de ella.

La firma de release se lee de `signing/keystore.properties` (excluido del repositorio) o de las variables `RECOPILA_STORE_FILE`, `RECOPILA_STORE_PASSWORD`, `RECOPILA_KEY_ALIAS` y `RECOPILA_KEY_PASSWORD`. Cómo conservar la clave para futuras actualizaciones: [docs/FIRMA_Y_ACTUALIZACIONES.md](docs/FIRMA_Y_ACTUALIZACIONES.md).

Si compilas con tu propia clave, recuerda registrar **su** SHA-1 en el cliente OAuth de Android.

### Pruebas incluidas

44 pruebas unitarias que cubren: comprobación de actualizaciones en GitHub Releases, análisis y normalización de enlaces, hashtags, buscador y filtros combinados, generación de metadatos (privacidad siempre `private`), protocolo de subida reanudable contra un servidor simulado (fragmentos, reanudación, sesión ya completada sin resubida, sesión caducada, errores 5xx, cuota agotada, renovación de token tras 401), consulta de canales y estado de vídeo, copias de seguridad, oEmbed/Open Graph, análisis de descarga autorizada y huella de archivos.

## Limitaciones conocidas

- La conexión con YouTube necesita que configures tu propio proyecto de Google Cloud (es gratuito).
- Si el proyecto OAuth está en modo **Prueba**, Google hace caducar la autorización a los 7 días; la app te pedirá volver a autorizar. Puedes pasar el proyecto a **Producción** para evitarlo (Google mostrará el aviso de app no verificada, que puedes aceptar para uso personal).
- Los canales de marca dependen de la cuenta elegida al autorizar; `channels.list(mine=true)` devuelve el canal asociado a esa autorización.
- Las miniaturas personalizadas en YouTube requieren que el canal esté verificado por teléfono; si no lo está, la miniatura se conserva en la app.
- La reproducción se hace en la app oficial de YouTube porque los vídeos privados no son reproducibles en reproductores integrados.

## Licencia

Uso personal. Consulta [LICENSE](LICENSE).
