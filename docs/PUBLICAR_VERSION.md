# Publicar una nueva versión

Cada vez que modifiques la app, publica una nueva versión en GitHub Releases. Las copias instaladas en los teléfonos la detectarán y ofrecerán actualizarse.

## Cómo detecta la app las actualizaciones

1. Al abrirse, y una vez al día en segundo plano, RecopilaVideos consulta la API pública de GitHub: `https://api.github.com/repos/JoseBueno89/RecopilaVideos/releases/latest`.
2. Si la etiqueta de la última Release (por ejemplo `v1.1.0`) es mayor que la versión instalada, muestra el diálogo **«Nueva versión disponible»** con las notas de la versión. Si la comprobación se hizo en segundo plano, avisa con una notificación.
3. Al pulsar **Actualizar ahora**, descarga la APK adjunta a la Release y comprueba tres cosas antes de instalar: que es RecopilaVideos, que es más reciente y que está **firmada con la misma clave**. Después abre el instalador de Android.
4. La primera vez, Android pide permitir que RecopilaVideos instale aplicaciones («Permitir de esta fuente»).
5. Al actualizar se conservan los vídeos, las categorías y los ajustes.

También puedes comprobarlo a mano en *Ajustes › Actualizaciones › Buscar actualizaciones*.

## Pasos para publicar

1. Haz y prueba tus cambios.
2. Sube la versión en `app/build.gradle.kts`:
   ```kotlin
   val appVersion = "1.1.0"
   ```
   El `versionCode` se calcula automáticamente (1.1.0 → 10100).
3. Ejecuta el script de publicación:
   ```powershell
   .\scripts\publicar-version.ps1 -Notas "- Novedad 1`n- Corrección 2"
   ```
   El script ejecuta las pruebas, compila y verifica la APK firmada, hace commit, crea la etiqueta `v1.1.0`, la sube y crea la Release con `RecopilaVideos.apk` adjunta.

Requisitos: haber iniciado sesión con `gh auth login` y tener la carpeta `signing/` con la clave original (ver [FIRMA_Y_ACTUALIZACIONES.md](FIRMA_Y_ACTUALIZACIONES.md)).

## Publicación manual (sin script)

```powershell
./gradlew.bat testDebugUnitTest assembleRelease
copy <RECOPILA_BUILD_DIR o app/build>\app\outputs\apk\release\app-release.apk release\RecopilaVideos.apk
git add -A; git commit -m "RecopilaVideos 1.1.0"
git tag -a v1.1.0 -m "RecopilaVideos 1.1.0"; git push origin main; git push origin v1.1.0
gh release create v1.1.0 "release\RecopilaVideos.apk#RecopilaVideos.apk" --title "RecopilaVideos 1.1.0" --notes "Novedades…"
```

## Reglas importantes

- El nombre del archivo adjunto debe terminar en `.apk`. Se recomienda `RecopilaVideos.apk` para que funcione el enlace fijo de descarga: `https://github.com/JoseBueno89/RecopilaVideos/releases/latest/download/RecopilaVideos.apk`.
- No marques la Release como *pre-release* ni como borrador: la app las ignora.
- La versión nueva debe ser **mayor** que la anterior.
- Firma **siempre** con la misma clave. Si no, Android no permite actualizar y la app descarta la APK.
- El repositorio debe ser **público** para que los teléfonos puedan consultar y descargar las versiones sin credenciales.
