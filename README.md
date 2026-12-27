<p align="center"><img src="docs/img/logo.png" width="160" alt="AQ-Helper"></p>

# AQ-Helper

Mod de Fabric para Minecraft 1.20.1, hecho para AquariumSMP. Toma una material list de Litematica y marca en el juego qué
contenedor del storage tiene cada material, también dentro de shulkers. Si no alcanza en el hall pero hay en el bulk, lo
dice y da la cantidad que pedir.

Solo busca dentro de las zonas registradas. No mueve items ni envía el pedido de restock.

![Cajas verdes y naranjas sobre los cofres del hall, con etiquetas de item y cantidad y la lista de materiales a la izquierda](docs/img/cajas.png)

*Verde: hay items sueltos. Naranja: están dentro de un shulker.*

## Requisitos

| Dónde | Qué |
|---|---|
| Servidor y cliente | Minecraft 1.20.1, Java 17, Fabric Loader 0.14.21 o más nuevo, Fabric API |
| Además en el cliente | Litematica y malilib (probado con 0.15.4 y 0.16.3) |

## Instalación

1. Copia el mismo `aqhelper-<versión>.jar` a `mods/` del **servidor** y de cada **cliente** que quiera usarlo.
2. En un jugador o en LAN basta con el cliente, porque el servidor va dentro del juego.

Quien no tenga el mod puede entrar igual al servidor: el mod no añade bloques ni items y solo envía datos a quien los
pide. Esto sale del código; no se probó con un cliente sin el mod.

Si el cliente tiene el mod y el servidor no, o usan versiones distintas del protocolo, el mod lo dice al intentar usarlo.

## Quién puede hacer qué

| Acción | Quién |
|---|---|
| Crear y borrar zonas | op (nivel 2) |
| Buscar | cualquier jugador con el mod |

En un jugador o en LAN sin trucos activados el anfitrión no es op y no puede crear zonas.

## Registrar zonas

1. Marca el área con la selección de área de Litematica. Varias subregiones cuentan como una sola zona con varias cajas.
2. Escribe `/aqhelper zonas`.
3. Pon un nombre (1 a 32 caracteres) y pulsa **Guardar como hall** o **Guardar como bulk**.

Para borrar una zona, selecciónala en la lista, pulsa **Borrar** y confirma. Puede haber varios halls y varios bulks,
en cualquier dimensión. Una zona admite hasta 256 cajas y 1024 chunks.

![Pantalla de zonas con una zona hall y una zona bulk guardadas](docs/img/zonas.png)

## Buscar

1. Abre la material list de Litematica.
2. Pulsa **Buscar en storage** (**Storage** si la ventana es pequeña).

![Material list de Litematica con el botón Buscar en storage abajo a la izquierda](docs/img/boton.png)

La pantalla se cierra y aparecen las cajas en el mundo y la lista en pantalla. Se busca lo que muestra la material list:
los materiales ignorados no entran.

- Cada contenedor con algo de la lista lleva una caja visible a través de las paredes. Un cofre doble es una sola caja.
- Las etiquetas salen a 8 bloques o menos, 12 como máximo.
- Con un contenedor del hall o del bulk abierto, se resaltan los slots que sirven.
- Cuentan cofres, cofres trampa, barriles y shulkers colocados.
- La tecla **N** oculta y muestra todo. Se cambia en Opciones, Controles. Con todo oculto el servidor deja de trabajar
  para ese jugador.

![Cofre grande abierto con los slots útiles resaltados en verde y los shulkers útiles en naranja](docs/img/slots.png)

## Cantidades

`necesario = (multiplicador - 1) * total + faltante - lo que lleva el jugador`

- Multiplicador, total y faltante son los de la material list. Lo que lleva el jugador incluye el contenido de sus
  shulkers.
- Se calcula al pulsar el botón. Lo que sacas después de un contenedor de una zona queda descontado aunque luego lo
  coloques en la obra. Si lo devuelves a un contenedor de una zona, vuelve a sumar.
- Volver a pulsar **Buscar en storage** empieza la cuenta de cero.
- El avance sobrevive a cambiar de dimensión y a reconectar.

## Qué dice la lista

![Lista de materiales con una fila en amarillo que pide restock de troncos de abeto](docs/img/restock.png)

Cada fila es: material, cantidad que te falta y estado. La cabecera es `AQ-Helper · <nombre de la lista>`. Con más de un
hall, `hall` va seguido de los nombres de los halls que lo tienen.

| Texto | Significado |
|---|---|
| `hall: 3 cofres` | El hall alcanza; hay de ese material en 3 contenedores. |
| `hall: dentro de shulker` | El hall alcanza, pero todo está dentro de shulkers. |
| `hall 320, bulk 1728   PEDIR RESTOCK: 64` | No alcanza en el hall y hay en el bulk. El último número es lo que hay que pedir. En amarillo. |
| `hall 100, faltan 28` | No alcanza en el hall y el bulk no tiene nada. |
| `no hay en hall ni bulk` | No hay nada de ese material en las zonas. |
| `leyendo · hall 64` | Todavía no alcanza con lo leído; falta terminar de leer. |
| `sin leer` | No alcanza con lo leído y quedan chunks que no se pudieron leer. |
| `leyendo 40 %` | Avance de la primera lectura. |
| `chunks sin leer: 3 · hay que entrar una vez en la zona` | Chunks guardados antes de 1.18 o que no se pudieron leer. |
| `Solo se muestran los 2000 contenedores más cercanos` | Hay más contenedores de los que se marcan. |
| `y 4 más` | La lista muestra 15 materiales. |
| `Todo recogido` | No queda nada pendiente. |

Una búsqueda admite 512 materiales; si la lista tiene más, se buscan los 512 que más faltan.

## Límites conocidos

- El descuento compara tu inventario al abrir y al cerrar el contenedor. Con el contenedor abierto, recoger del suelo un
  item de la lista lo descuenta, y tirar uno que ya llevabas lo vuelve a sumar.
- Lo que tiras directamente del cofre al suelo no se descuenta.
- Morir en ese momento, o cerrar con el inventario lleno y un stack en el cursor, puede contar como sacado.
- Lo que sacas de un shulker que tú colocaste no se vuelve a descontar, pero después de reconectar ese shulker cuenta
  como storage.
- Los servidores detrás de la misma dirección de proxy comparten el avance guardado.
- Los chunks guardados antes de 1.18 no se pueden leer hasta que alguien entre en ellos.
- Las hoppers no se cuentan.
- De un contenedor con más de 32 materiales de la lista solo se envían los 32 más abundantes, así que su caja puede
  desaparecer mientras la lista sigue contando el resto.
- Lo que falta nunca pasa de lo que pedía la lista al empezar la búsqueda. Si ya sacaste algo de un material, guardar
  después ese material recién conseguido cuenta como devolverlo, hasta lo sacado: la lista puede pedir de más hasta que
  vuelvas a buscar.
- Con C2ME, si guardar un chunk tarda más de 2 segundos después de descargarse, sus cantidades pueden ser viejas hasta
  que vuelva a cargarse.

## Dónde se guardan los archivos

| Dónde | Archivo |
|---|---|
| Servidor | `<mundo>/aq-helper/zones.json`: las zonas |
| Cliente | `config/aqhelper/progress`: lista y avance de cada servidor y cuenta |

El índice del storage solo está en memoria y se rehace con la siguiente búsqueda.

## Mediciones

### Servidor

2000 cofres dobles (4000 mitades con 27 shulkers de 27 stacks), 512 materiales buscados, chunks cargados, ticks a
50 ms. Servidor de pruebas en un equipo de 4 hilos con otro juego abierto. Los shulkers se abren fuera del hilo del
servidor. "Un item" es un solo tipo de item por shulker, como en un storage ordenado; "mixed" es un item distinto en
cada stack. Cada ejecución hace dos búsquedas seguidas en la misma JVM, las dos desde un índice vacío.

Primera búsqueda después de arrancar el servidor:

| | un item 1 | un item 2 | un item 3 | mixed 1 | mixed 2 |
|---|---|---|---|---|---|
| Primera lectura, en ticks (máximo aceptado: 1200) | 258 (13 s) | 245 (12 s) | 237 (12 s) | 225 (11 s) | 235 (12 s) |
| Mediana por tick mientras lee | 0,32 ms | 0,32 ms | 0,31 ms | 0,31 ms | 0,32 ms |
| Percentil 99 mientras lee | 3,4 ms | 3,4 ms | 6,5 ms | 4,2 ms | 3,4 ms |
| Percentil 99 de todos los ticks | 2,5 ms | 1,9 ms | 1,8 ms | 1,5 ms | 2,3 ms |
| Tick máximo | 5,4 ms | 10,6 ms | 11,3 ms | 6,8 ms | 5,5 ms |
| Ticks de más de 1 ms | 9 de 374 | 8 de 375 | 8 de 364 | 10 de 473 | 19 de 474 |
| Cambio visto en, como mucho (tope: 40 ticks, 2 s) | 16 | 16 | 20 | 36 | 35 |

Las búsquedas siguientes:

| | un item 1 | un item 2 | un item 3 | mixed 1 | mixed 2 |
|---|---|---|---|---|---|
| Primera lectura, en ticks (máximo aceptado: 1200) | 147 (7 s) | 145 (7 s) | 147 (7 s) | 150 (7 s) | 153 (8 s) |
| Mediana por tick mientras lee | 0,30 ms | 0,30 ms | 0,30 ms | 0,30 ms | 0,30 ms |
| Percentil 99 mientras lee (tope: 1 ms) | 0,84 ms | 0,74 ms | 1,15 ms | 1,44 ms | 1,46 ms |
| Percentil 99 de todos los ticks (tope: 1 ms) | 0,72 ms | 0,61 ms | 0,95 ms | 1,42 ms | 0,92 ms |
| Tick máximo | 1,0 ms | 0,9 ms | 2,0 ms | 1,9 ms | 1,5 ms |
| Ticks de más de 1 ms | 1 de 284 | 0 de 284 | 2 de 284 | 7 de 384 | 3 de 389 |
| Cambio visto en, como mucho (tope: 40 ticks, 2 s) | 16 | 16 | 16 | 30 | 32 |

**El tope de 1 ms por tick no se cumple en los primeros ticks de la primera búsqueda después de arrancar (máximo medido:
11,3 ms), con la JVM todavía sin compilar ese código.** En las búsquedas siguientes tampoco se cumple siempre: el
percentil 99 mientras lee pasa de 1 ms en una de las tres ejecuciones de un item y en las dos mixed. En una medición
aparte, esos ticks eran unos 0,3 ms de trabajo del mod y el resto el hilo del servidor esperando una CPU libre, sin
recolector de basura.

Con un item distinto en cada stack un cambio tarda hasta 36 ticks (1,8 s) en verse.

### Cliente

GTX 1050 con otro juego abierto, 500 cajas, 12 etiquetas y una lista de 16 materiales: 0,18 ms más por frame de media con
el render encendido; 0,02 a 0,04 ms sin etiquetas.

## Probado y sin probar

Probado: tests unitarios y de juego, y el cliente real con Litematica y malilib:

- En un jugador.
- A través de Velocity 3.4.0 sin forwarding, delante de un mundo abierto por otro cliente.
- Con un jugador sin op, que puede buscar y al que se le niega guardar y borrar zonas.
- Con dos jugadores buscando a la vez.

Los tests de juego del servidor pasan con Lithium 0.11.4 y C2ME 0.2.0+alpha.11.18 puestos a la vez. Con C2ME,
`chunkWaitingToUnloadIsReadFromMemory` termina sin hacer nada, porque el chunk se descarga en el acto y no se puede
montar el caso.

**Sin probar:**

- Un servidor dedicado.
- Un proxy con varios servidores o con forwarding, y otros proxies.
- Sodium, Iris y shaders en un cliente en marcha.
- Un cliente sin el mod.
- Fabric Loader 0.14.21.

## Compilar y probar

```
./gradlew build          # compila, pasa los tests unitarios y escribe build/libs/aqhelper-<versión>.jar
./gradlew test
./gradlew runGametest    # tests de juego en un servidor de pruebas
./gradlew runServer      # servidor de desarrollo en run-server/ (eula=true en run-server/eula.txt la primera vez)
./gradlew runClient      # cliente de desarrollo en run-client/
```

Hace falta un JDK 17 para ejecutar Gradle. Con `-Daqhelper.profile=true` como argumento de la JVM, el mod escribe en el
log la media y el máximo de su tiempo por tick y por frame, cada 200 muestras.

### Repetir la medición del servidor

```
./gradlew runGametest -Pbench          # la tabla de arriba; tarda un par de minutos y usa hasta 4 GB
./gradlew runGametest -Pbench=mixed    # un item distinto en cada stack
```

El resultado sale en las líneas `AQ-Helper bench:` del log. Los tiempos dependen del equipo y de lo que esté ejecutando.
La tarea termina como fallida cuando el percentil 99 pasa de 1 ms, como en 3 de las 5 ejecuciones de las tablas. La fila
"Cambio visto en, como mucho" sale de 5 cambios por búsqueda. El envío del resultado no está en las cifras por tick.

### Con otros mods de servidor

Copia sus jars a `run-compat/mods/` y ejecuta `./gradlew runGametest -Pcompat`.

## Versiones y licencia

GitHub Actions ejecuta `./gradlew build` en los push a `main` y a ramas `mc-*`, y en los pull request. Los push a esas
ramas publican además una release con el jar, si `mod_version` de `gradle.properties` todavía no tiene una. Licencia MIT,
ver `LICENSE`.
