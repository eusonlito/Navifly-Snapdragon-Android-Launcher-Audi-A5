# Telemetría nativa del firmware

Esta carpeta conserva una única investigación reproducible del firmware del
Navifly/Mekede. Su objetivo es determinar si podemos sustituir EventCenter y
obtener directamente del MCU datos que hoy no llegan al launcher.

## Resultado actual

EventCenter es el puente entre el hardware y Android: abre `/dev/ttyHS1` a
115200 baudios, decodifica tramas MCU y publica el resultado por Binder,
broadcasts y `SysVarProvider`. La sustitución es técnicamente posible, pero una
APK ordinaria no puede abrir ese dispositivo en la unidad analizada. Las apps
de fabricante relevantes usan UID 1000 y la misma firma de plataforma.

La recomendación es mantener EventCenter en producción mientras se construye
un receptor compatible y se valida el protocolo de forma pasiva. Un reemplazo
directo sólo debe intentarse con instalación como aplicación de sistema,
permisos SELinux correctos y una vía de recuperación del dispositivo.

## Estado

La investigación sigue abierta (fase 2 del [plan](PLAN.md)). En producción el
launcher no lee el puerto ni usa ningún componente nativo propio: consume
únicamente el callback Binder `setDashBoardCallback` del `EventService` y el
`SysVarProvider` de EventCenter (velocidad, RPM, combustible, temperatura
exterior, odómetro, puertas, cinturón, freno de mano y luces). No usa el
broadcast `8902MOD` ni los extras `youhao`/`xushilicheng`, y la autonomía y el
consumo mostrados son estimaciones locales, no datos del vehículo. Los
resultados de este directorio son hallazgos del dispositivo, no
comportamiento del launcher.

## Documentos

- [Tarea](TASK.md): alcance y restricciones.
- [Plan](PLAN.md): fases de investigación e implementación.
- [Flujo eficiente](WORKFLOW.md): cómo reutilizar el snapshot y evitar análisis repetidos.
- [Logs del sistema](SYSTEM-LOGS.md): catálogo incremental y resultados de LogCapture.
- [Snapshot](SNAPSHOT.md): procedencia e integridad del paquete.
- [Arquitectura](ARCHITECTURE.md): ruta MCU → EventCenter → consumidores.
- [Protocolo](PROTOCOL.md): tramas y campos confirmados.
- [Viabilidad](FEASIBILITY.md): alternativas, riesgos y decisión recomendada.
- [Cola](QUEUE.md): preguntas pendientes y capturas necesarias.
- [Evaluación 2026-11-07](FIRMWARE-2026-11-07.md): diagnóstico estático del firmware en dispositivo.
- [Análisis OTA `update14_HdBT.zip` (2026-11-19)](FIRMWARE-2026-11-19-GT7H-HDBT.md): particiones, aviso de compatibilidad `GT7H-CAR`/`HdBT` vs `GT7HPro-CAR`, reemplazabilidad de Android, diff de `EventCenter`, eventos MMI aprovechables y guía de actualización conservando datos.
- [Catálogo](APPS.md): las 28 aplicaciones y sus fichas individuales
  (`APP-<paquete>.md`; `tools/firmware-analysis` las regenera y comprueba).

Los APK, fuentes decompiladas y binarios no se versionan. Sólo se versionan los
índices, hashes y conclusiones reproducibles.
