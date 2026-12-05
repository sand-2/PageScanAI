# PageScan AI · Beta 0.1

Aplicación Android nativa en Kotlin para supervisar un escáner de libros. La interfaz está bloqueada en horizontal y reserva aproximadamente 70 % para la cámara y 30 % para el control.

## Incluido en esta beta

- Vista previa continua con CameraX y captura de imagen después de `EVT:PAGE_TURNED` más 600 ms.
- Seguimiento de pares de páginas, página inicial configurable y contador de capturas independiente.
- Room guarda libros y registros de inspección; también conserva la ruta local de las imágenes. Al volver a abrir un libro se restaura la secuencia.
- Modo de simulación con pruebas de salto, duplicado, daño, inversión y desenfoque.
- Modo manual sin IA: el operador introduce las dos páginas y confirma si están correctas.
- Inspección opcional de imagen con `gpt-4o-mini`; la clave se cifra con AES/GCM y Android Keystore.
- Consulta local sobre libros y capturas; al activar IA, la respuesta usa solamente los resultados recuperados de Room.
- Bluetooth Classic SPP con lista de dispositivos emparejados, parada y reanudación.
- Al detectar una falla se bloquea la captura hasta que el operador confirma las páginas para continuar. Puede abrirse un borrador de correo con asunto, destinatario, detalle y fotografía adjunta. La aplicación nunca envía el correo por su cuenta.

## Protocolo del controlador

Empareja el controlador en Ajustes de Android y conéctalo desde la aplicación. La conexión usa el UUID SPP estándar `00001101-0000-1000-8000-00805F9B34FB`. El controlador debe enviar una línea terminada en salto de línea:

```text
EVT:PAGE_TURNED
```

La aplicación espera 600 ms, toma una foto y procesa el resultado. Si pasa envía `CMD:CONTINUE`; ante falla envía `CMD:STOP`; al confirmar la recuperación envía `CMD:RESUME`. En simulación, los eventos se pueden disparar desde la pantalla sin hardware.

## Requisitos para compilar

- JDK 17 o superior. Android Studio incluye un JDK compatible.
- Android SDK Platform 37 y Build Tools instalados.
- Gradle Wrapper 9.6.1 ya incluido en el proyecto.
- Conexión a Internet durante la primera compilación para descargar dependencias.

Abre esta carpeta en Visual Studio Code. En Windows compila con:

```powershell
./gradlew.bat assembleDebug
```

El APK de depuración quedará en `app/build/outputs/apk/debug/app-debug.apk`. Para instalarlo con un teléfono conectado y depuración USB habilitada:

```powershell
./gradlew.bat installDebug
```

La clave de OpenAI se introduce desde Ajustes/Modo IA en el teléfono; nunca se agrega al proyecto. Las llamadas a OpenAI requieren conexión a Internet y generan consumo en la cuenta asociada a esa clave.

## Alcance y limitaciones de Beta 0.1

- La inspección IA de página, orientación, daño y legibilidad depende de una fotografía estable y del criterio del modelo; debe validarse con el libro, la óptica y la iluminación reales antes de controlar un mecanismo sin supervisión.
- El protocolo del controlador implementa líneas SPP con `EVT:PAGE_TURNED`, `CMD:STOP` y `CMD:RESUME`; adáptalo si el firmware usa otros mensajes o delimitadores.
- El índice local conserva libros y capturas; no importa documentos completos ni hace OCR masivo. Las respuestas de biblioteca solo pueden usar metadatos e historial almacenados.
- El borrador de correo se abre en una aplicación de correo del teléfono para revisión y envío manual.
- El APK de depuración se compiló correctamente con Gradle 9.6.1.
- No se pudo ejecutar la app en un emulador: el Android Emulator requiere aceleración de hardware, que no está disponible en este equipo. ADB no detectó un teléfono conectado. La simulación está incluida en la app, pero sus controles no se pudieron recorrer en tiempo de ejecución aquí; se deben probar en tu teléfono.
