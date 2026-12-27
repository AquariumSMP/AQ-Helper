# AQ-Helper: diseño

Fecha: 2026-12-26. Estado: aprobado por el usuario el 2026-12-26.

Las decisiones marcadas **[usuario]** las tomó el usuario. Las marcadas **[propuesta]** son del autor del documento y se pueden corregir.

## Para qué

Al construir una litematica en AquariumSMP hay que juntar los materiales en el main storage. Hoy eso significa recorrer el hall buscando en qué cofre está cada cosa, y a veces el item no está en el hall sino en el bulk remoto, así que hay que pedir restock.

AQ-Helper toma la material list de Litematica, muestra dentro del juego qué cofre tiene cada material (también si está en un shulker dentro del cofre) y avisa cuando falta en el hall pero hay en el bulk.

## Objetivos

1. **[usuario]** Encontrar items sueltos, shulkers e items dentro de shulkers dentro de cofres, a partir de la material list de Litematica.
2. **[usuario]** Mostrarlo de forma gráfica en el mundo.
3. **[usuario]** Seleccionar qué zonas son halls y cuál es el bulk.
4. **[usuario]** Avisar cuando un material no alcanza en el hall pero está en el bulk.
5. **[usuario]** No causar lag en el cliente ni en el servidor.
6. **[usuario]** Tecla para encender y apagar el render.
7. **[usuario]** Integración con Litematica mediante un botón.

## Fuera de alcance

- Enviar el pedido de restock o activar el bulk. El mod avisa y dice cuánto falta; nada más.
- Buscar fuera de las zonas registradas. Es deliberado: el mod no debe servir para espiar bases ajenas.
- Funcionar en servidores que no tengan el mod instalado. El cliente lo dice con un mensaje y no hace nada más.
- Otras versiones de Minecraft distintas de 1.20.1.
- Mover items automáticamente.

## Lo que haría que fracase

- Que baje los TPS o los FPS de forma medible.
- Que mande a un cofre que ya no tiene el item sin indicar que el dato es viejo.
- Que obligue a cargar chunks.

## Enfoques considerados

| Enfoque | A favor | En contra |
|---|---|---|
| A. Solo cliente, leyendo cofres con pcaSyncProtocol | No toca el servidor | No ve el bulk desde el hall; solo recuerda lo último visto |
| **B. Cliente y servidor (elegido)** | Ve hall y bulk; un solo lector | Hay que instalar el jar en el servidor |
| C. B con A de respaldo | Funciona en cualquier servidor | Dos lectores que mantener |

**[usuario]** Eligió B. También eligió un mod aparte en lugar de ampliar Hyperlink.

## Restricciones comprobadas

- Instancia del usuario: Fabric loader 0.19.3, Fabric API 0.92.9+1.20.1, Litematica 0.15.4, malilib 0.16.3, Sodium 0.5.13, Iris 1.7.6. El mod no debe exigir versiones mayores. La versión del servidor no se conoce, así que el mínimo declarado es loader 0.14.21, el que usa `carpet-aquarium-addons`, y Fabric API sin versión mínima. **[propuesta]**
- Litematica 0.15.4 expone lo necesario: `DataManager.getMaterialList()`, `MaterialListBase.getMaterialsMissingOnly(boolean)`, `MaterialListBase.getMultiplier()`, `MaterialListEntry.getCountMissing()` y `getCountAvailable()`, `DataManager.getSelectionManager().getCurrentSelection()`, `AreaSelection.getAllSubRegionBoxes()`.
- `GuiMaterialList.initGui()` coloca su fila inferior de botones en `height - 22`. Ahí entra el botón nuevo.
- `DataManager.clear()` borra la material list actual, así que AQ-Helper guarda su propia copia al pulsar el botón.
- `ServerChunkManager.threadedAnvilChunkStorage` es público y hereda `VersionedChunkStorage.getNbt(ChunkPos)`, que devuelve `CompletableFuture<Optional<NbtCompound>>`. Permite leer del disco un chunk descargado sin cargarlo.
- El servidor no tiene Litematica. Las clases que la usan van solo en el cliente, y sus mixins se aplican solo si Litematica está presente. Hyperlink ya resuelve lo mismo con Xaero en `XaeroMixinPlugin`.

Código propio que sirve de referencia:

- `hyperlink-mod`: handshake con versión (`common/net/Protocol.java`, `Handshake.java`), escritura atómica (`common/storage/AtomicFile.java`), estructura de Gradle y tests.
- `CARPET/Litematica` (1.12.2): `ContainerItemCounter` para el conteo recursivo y `MaterialFinder` para el emparejamiento. Se reutiliza la lógica, no el código, porque usa la API de 1.12.

## Cómo se usa

### Registrar zonas (una vez, solo ops)

1. El op marca el área con la selección normal de Litematica. Una selección con varias subregiones cuenta como una sola zona con varias cajas.
2. Abre la pantalla de zonas de AQ-Helper, escribe un nombre y pulsa "Guardar como hall" o "Guardar como bulk".
3. Puede haber varios halls y varios bulks. Cada zona se puede borrar desde la misma pantalla, con confirmación.

**[propuesta]** Usar la selección de Litematica evita crear otra herramienta de selección. **[propuesta]** Solo ops (nivel 2) crean y borran zonas; cualquier jugador con el mod puede buscar. El usuario confirmó que tiene op en AquariumSMP.

### Buscar

1. En la material list de Litematica se pulsa el botón nuevo "Buscar en storage".
2. La pantalla se cierra y aparecen las cajas en el mundo y la lista en el HUD.
3. La tecla de render apaga y enciende todo. Con el render apagado el servidor deja de trabajar para ese jugador.
4. Al recoger items, los materiales completos desaparecen de la lista y del mundo.

```
AQ-Helper · casa.litematic
Stone        3456   hall: 2 cofres
Oak Log       640   hall: dentro de shulker
Glass        1200   hall 300, bulk 5184   PEDIR RESTOCK: 900
Sea Lantern    96   no hay en hall ni bulk
```

### Qué se ve en el mundo

- Una caja visible a través de paredes sobre cada contenedor que tiene algo de la lista. Un cofre doble es una sola caja.
- Verde: el item está suelto. Naranja: está dentro de un shulker.
- Texto con item y cantidad solo en los contenedores cercanos, para no llenar la pantalla.
- Dentro del cofre abierto se resaltan los slots que sirven, incluidos los shulkers que contienen el material.
- Las cajas también se muestran en el bulk cuando el jugador está allí.

## Reglas de los datos

- **Cantidad necesaria al pulsar el botón:** `(multiplicador - 1) * total + faltante - lo que lleva el jugador`. Lo que lleva incluye el contenido de los shulkers de su inventario. El HUD propio de Litematica puede mostrar otro número, porque no resta el inventario.
- **Descuento al recoger [usuario]:** todo lo que el jugador saca de un contenedor de las zonas se descuenta y sigue descontado aunque después lo deje en la obra. Si lo devuelve a un contenedor de las zonas, vuelve a sumar, sin pasar nunca de lo que pedía la lista al empezar. Se mide comparando el inventario, con el contenido de sus shulkers, al abrir y al cerrar el contenedor. Un shulker colocado en el suelo que se rompe y se recoge no cuenta como recogido del storage. Lo que se saca de un shulker que el propio jugador colocó en esa sesión tampoco cuenta, porque ya se descontó al sacar el shulker del cofre.
- **Copia de la lista:** se toma al pulsar el botón y dura hasta pulsarlo otra vez, que empieza de cero. Sobrevive a cambios de dimensión y a reconectar. La lista y lo ya recogido se guardan en un archivo del cliente, por servidor, para no perder el avance al cerrar el juego. **[propuesta]**
- **Emparejamiento:** por id de item, sin NBT. Las material lists de bloques no necesitan más.
- **Contenedores:** cofres, cofres trampa, barriles y shulkers colocados. Las hoppers se excluyen porque los items de los filtros darían resultados falsos.
- **Shulkers:** se cuenta su contenido, y también el shulker como item si la lista lo pide.
- **Estado de cada material:**

| Hall | Bulk | Se muestra |
|---|---|---|
| alcanza | cualquiera | dónde está |
| no alcanza | hay | dónde está lo que haya, y "PEDIR RESTOCK" con la cantidad: el menor valor entre lo que falta en el hall y lo que hay en el bulk |
| no alcanza | no hay | dónde está lo que haya, y cuánto falta en total |

- **Varias zonas:** se suman todos los halls entre sí y todos los bulks entre sí, en cualquier dimensión. Si hay más de un hall, la lista dice en cuál está cada material. **[propuesta]**
- **Frescura:** en chunks cargados, un cambio en un contenedor se refleja en 2 segundos como máximo. En chunks descargados el contenido no puede cambiar, así que lo leído del disco sigue siendo actual.
- **Lectura incompleta:** mientras una zona no se haya leído entera, la lista dice "leyendo" y no "no hay" ni "PEDIR RESTOCK". Si un chunk no se puede leer, por ejemplo porque se guardó antes de 1.18, la lista dice cuántos quedaron sin leer.

## Servidor

- **Zonas** en `<mundo>/aq-helper/zones.json`: nombre, tipo, dimensión y cajas.
- **Índice** solo en memoria, por zona y chunk: posición, item, cantidad suelta y cantidad en shulkers. No se guarda en disco: se rehace con la primera búsqueda.
- **Cuándo lee:** solo mientras al menos un jugador tiene una búsqueda activa. Varios jugadores comparten la misma lectura. Al terminar la última búsqueda la lectura queda en pausa 60 segundos: no trabaja por tick, conserva el índice y solo anota qué contenedores cambian. Así volver a encender el render es inmediato y nadie puede forzar una lectura completa cada segundo. Después se descarta todo.
- **Chunks cargados:** se leen en el hilo principal con límite de tiempo por tick, empezando por los más cercanos al jugador. Ese hilo solo suma los items sueltos y anota los shulkers; abrirlos se hace en otro hilo, directo del NBT y sin crear `ItemStack`.
- **Chunks descargados:** se lee su NBT del disco con `getNbt`, con pocas lecturas a la vez para no frenar la carga normal de chunks, y se cuenta fuera del hilo principal. Así el bulk remoto se conoce desde el hall. Si un chunk ya leído se descarga, se conserva su lectura. Un chunk recién descargado se lee del disco 2 segundos después, porque C2ME lo guarda con retraso.
- **Cambios:** después de la primera lectura solo se vuelven a leer los contenedores marcados como cambiados, mediante un mixin en `BlockEntity.markDirty` que comprueba un booleano, y otro igual en `WorldChunk.removeBlockEntity` para los contenedores que se rompen. Hay que confirmar que las hoppers optimizadas de Lithium también pasan por ahí.
- Nunca carga chunks.

## Red

Canales propios `aqhelper:*`, con handshake de versión como en Hyperlink:

- Cliente a servidor: iniciar búsqueda con la lista de ids, detener búsqueda, crear zona, borrar zona.
- Servidor a cliente: versión, lista de zonas, resultados (totales por item y posiciones).

El servidor valida todo lo que recibe: permiso de op para las zonas, máximo 512 ids por búsqueda, una búsqueda por segundo por jugador, tamaño máximo de zona de 1024 chunks y largo de los nombres. Los resultados se limitan a 2000 posiciones por jugador, las más cercanas primero, y se avisa si hubo recorte. Solo se reenvían cuando cambian.

## Rendimiento

Cero costo absoluto no existe, así que el compromiso son topes medidos:

| Dónde | Tope |
|---|---|
| Servidor, nadie buscando | sin trabajo por tick; solo comprobar un booleano en cada `markDirty`, y durante los 60 s de pausa anotar los contenedores de zona que cambian |
| Servidor, con búsquedas activas | 1 ms por tick en total, sin importar cuántos jugadores busquen |
| Cliente, render apagado | sin trabajo por frame |
| Cliente, render encendido con 500 cajas | 0,2 ms por frame |

La geometría de las cajas se construye una vez y se rehace solo cuando cambian los resultados.

La consecuencia del tope del servidor es que la primera lectura de un storage muy grande tarda. Con 2000 cofres dobles llenos de shulkers se midieron entre 7 y 13 segundos; el máximo aceptado es 60. El tope de 1 ms por tick no se cumple en los primeros ticks de la primera búsqueda después de arrancar el servidor, ni siempre después con el equipo ocupado: las cifras están en el README. Lo más cercano aparece primero y el HUD muestra el progreso.

## Pruebas

- Tests unitarios para el conteo con shulkers, el descuento al recoger y devolver, el emparejamiento, los estados de restock, la validación de paquetes y el guardado de zonas y del avance de la búsqueda.
- Prueba real con servidor dedicado y cliente: zona hall con cofres dobles y shulkers, zona bulk cargada y descargada, jugador sin op.
- Medición con un storage de 2000 cofres dobles llenos de shulkers. Si no cumple los topes, no se entrega.
- Prueba en la instancia real del usuario con Sodium e Iris, con y sin shaders.
- Prueba del servidor con Lithium y C2ME, que cambian las hoppers y la lectura de chunks.

## Lo que decide quien construye

- Nombres de clases y formato exacto de los paquetes y del índice.
- Posición exacta del botón si la fila inferior no tiene espacio en ventanas pequeñas.
- Tecla por defecto, que no debe chocar con las que el usuario ya tiene, y siempre configurable en Controles.
- Colores exactos, tamaño del texto y distancia de las etiquetas.

## Datos del proyecto

- **[propuesta]** Carpeta `../aq-helper`, id `aqhelper`, paquete `com.judamar.aqhelper`, licencia MIT, textos en español como en Hyperlink.
- Un solo jar para cliente y servidor. El servidor necesita solo Fabric API; el cliente además Litematica y malilib.
