# Configuración de Google Cloud para RecopilaVideos

Esta guía deja preparado tu proyecto de Google Cloud para que RecopilaVideos pueda subir vídeos **privados** a tu canal de YouTube. Es gratuito y solo hay que hacerlo una vez.

Datos que vas a necesitar:

| Dato | Valor |
|---|---|
| Nombre del paquete | `com.recopilavideos.app` |
| Huella SHA-1 de la APK publicada | `7F:3B:07:7D:FF:36:64:DD:0B:FF:7B:95:C3:26:02:D1:43:3B:23:5E` |

La app también muestra ambos datos en *Ajustes › Configuración de Google Cloud* y en la pantalla de error del asistente si la conexión falla.

---

## 1. Crear el proyecto

1. Entra en <https://console.cloud.google.com/> con tu cuenta de Google.
2. En el selector de proyectos (arriba a la izquierda) pulsa **Nuevo proyecto**.
3. Nombre: `RecopilaVideos` (o el que quieras). Pulsa **Crear** y selecciónalo.

## 2. Habilitar YouTube Data API v3

1. Menú › **APIs y servicios** › **Biblioteca**.
2. Busca **YouTube Data API v3**, ábrela y pulsa **Habilitar**.

Si no lo haces, la app mostrará: *«YouTube Data API v3 no está habilitada en tu proyecto de Google Cloud»*.

## 3. Configurar la pantalla de consentimiento OAuth

Menú › **Google Auth Platform** (en consolas antiguas: *APIs y servicios › Pantalla de consentimiento de OAuth*).

1. **Branding / Información de la aplicación**
   - Nombre de la aplicación: `RecopilaVideos`.
   - Correo de asistencia: tu correo.
   - Información de contacto del desarrollador: tu correo.
2. **Audience / Público**
   - Tipo de usuario: **Externo**.
   - Estado de publicación: **Prueba** (recomendado para empezar).
   - En **Usuarios de prueba** pulsa **Add users** y añade la cuenta de Google con la que vas a conectar el canal.
3. **Data access / Acceso a datos** › **Add or remove scopes** y añade:
   - `https://www.googleapis.com/auth/youtube.upload`
   - `https://www.googleapis.com/auth/youtube.readonly`
   - `https://www.googleapis.com/auth/userinfo.email`
   
   Guarda los cambios.

## 4. Crear el cliente OAuth de Android

1. **Google Auth Platform** › **Clients** › **Create client** (o *APIs y servicios › Credenciales › Crear credenciales › ID de cliente de OAuth*).
2. Tipo de aplicación: **Android**.
3. Nombre del paquete: `com.recopilavideos.app`.
4. Huella digital del certificado SHA-1: `7F:3B:07:7D:FF:36:64:DD:0B:FF:7B:95:C3:26:02:D1:43:3B:23:5E`.
5. Pulsa **Crear**.

No hace falta copiar el ID de cliente en ninguna parte: Google Play Services reconoce la app por su paquete y su firma. No se usa ningún secreto de cliente.

> Los cambios pueden tardar unos minutos en propagarse. Si el asistente muestra `DEVELOPER_ERROR`, espera 5–10 minutos y comprueba que el paquete y la SHA-1 coinciden exactamente.

## 5. Conectar desde la app

1. Abre RecopilaVideos › **CONECTAR CON GOOGLE**.
2. Elige la cuenta (debe estar en *Usuarios de prueba* si el proyecto está en modo Prueba).
3. Google mostrará el aviso «Google no ha verificado esta aplicación»: es tu propio proyecto, pulsa **Continuar**.
4. Concede los permisos solicitados.
5. Selecciona tu canal, revisa la confirmación y pulsa **FINALIZAR CONFIGURACIÓN**.

## Problemas frecuentes

| Mensaje | Causa y solución |
|---|---|
| `DEVELOPER_ERROR` | El cliente OAuth Android no existe o el paquete/SHA-1 no coincide. Revisa el paso 4. |
| *access_denied* / la cuenta no puede continuar | La cuenta no está en *Usuarios de prueba*. |
| «YouTube Data API v3 no está habilitada…» | Repite el paso 2 en el mismo proyecto donde creaste el cliente. |
| «La cuenta no tiene ningún canal de YouTube» | Crea un canal en la app de YouTube (*Tu canal › Crear canal*). |
| «Se ha agotado la cuota diaria…» | La cuota se renueva a medianoche (hora del Pacífico). Puedes solicitar más en *APIs y servicios › YouTube Data API v3 › Cuotas*. |
| La app pide volver a autorizar cada semana | El proyecto está en modo Prueba (Google caduca la autorización a los 7 días). Pasa el proyecto a **Producción** en *Audience* para evitarlo. |

## Revocar el acceso

- Desde la app: *Ajustes › Desconectar* (revoca la concesión y borra la configuración local).
- Desde Google: <https://myaccount.google.com/permissions> › RecopilaVideos › Quitar acceso. La app lo detectará y te avisará con una notificación.
