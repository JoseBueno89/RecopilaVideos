# Firma de la APK y futuras actualizaciones

Android solo permite instalar una actualización de RecopilaVideos encima de la versión instalada si **ambas están firmadas con la misma clave**. Además, la huella SHA-1 de esa clave está registrada en tu cliente OAuth de Google Cloud. Por eso la clave de firma es imprescindible y hay que conservarla.

## Dónde está la clave

En el equipo donde se compiló la v1.0.0:

```
RecopilaVideos/signing/recopilavideos-release.jks   ← almacén de claves (PKCS12)
RecopilaVideos/signing/keystore.properties          ← contraseña y alias
```

La carpeta `signing/` está excluida en `.gitignore`: **nunca se sube a GitHub**.

| Dato | Valor |
|---|---|
| Alias | `recopilavideos` |
| Algoritmo | RSA 4096 bits, validez 10 000 días |
| SHA-1 | `7F:3B:07:7D:FF:36:64:DD:0B:FF:7B:95:C3:26:02:D1:43:3B:23:5E` |
| SHA-256 | `60:0E:E9:68:F6:A6:BB:4F:C5:03:36:54:3E:F7:AF:38:FB:E2:86:FB:6D:7E:DB:51:76:37:F5:AD:AD:34:BC:89` |

## Cómo conservarla

1. Haz **al menos dos copias** de la carpeta `signing/` en sitios distintos: por ejemplo, un USB o disco externo y un gestor de contraseñas o almacenamiento cifrado.
2. Guarda la contraseña de `keystore.properties` también en tu gestor de contraseñas.
3. No envíes la clave por correo ni la publiques en ningún repositorio.

Si pierdes la clave **no podrás actualizar** la app instalada: tendrías que desinstalarla (exportando antes una copia de seguridad JSON), generar una clave nueva, registrar su nueva SHA-1 en el cliente OAuth de Google Cloud e instalar la nueva APK.

## Publicar una actualización

1. Aumenta `versionCode` y `versionName` en `app/build.gradle.kts`.
2. Restaura `signing/` en la raíz del proyecto (o define las variables `RECOPILA_STORE_FILE`, `RECOPILA_STORE_PASSWORD`, `RECOPILA_KEY_ALIAS` y `RECOPILA_KEY_PASSWORD`).
3. Compila con `./gradlew testDebugUnitTest assembleRelease`.
4. Verifica la firma:
   ```bash
   apksigner verify --print-certs app/build/outputs/apk/release/app-release.apk
   ```
   La SHA-1 debe coincidir con la de la tabla anterior.
5. Publica la APK en una nueva Release de GitHub.
