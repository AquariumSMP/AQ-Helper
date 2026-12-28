<p align="center"><img src="docs/img/logo.png" width="160" alt="AQ-Helper"></p>

# AQ-Helper

Mod de Fabric para Minecraft 1.20.1, hecho para AquariumSMP. Marca en el juego qué contenedor del storage tiene cada
material de una material list de Litematica, o cualquier item que busques, también dentro de shulkers. Si no alcanza en
el hall pero hay en el bulk, dice qué hall vaciar para que llegue el restock, o a cuál viene en camino.

También cuenta todo lo que hay en un storage, por ejemplo el de una quarry.

Y si varios juntan los materiales de una litematica en los mismos cofres, lo que ya está ahí se descuenta de la lista de
todos.

Solo busca dentro de las zonas registradas. No mueve items ni envía el pedido de restock.

![Cajas verdes y naranjas sobre los cofres del hall, con etiquetas de item y cantidad y la lista de materiales a la izquierda](docs/img/cajas.png)

*Verde: hay items sueltos. Naranja: están dentro de un shulker.*

## Requisitos

| Dónde | Qué |
|---|---|
| Servidor y cliente | Minecraft 1.20.1, Java 17, Fabric Loader 0.14.21 o más nuevo, Fabric API |
| Además en el cliente | Litematica y malilib (probado con 0.15.4 y 0.16.3) |

Solo el storage temporal necesita además Syncmatica en el cliente (probado con 0.3.11), para compartir la litematica.

Los estados dentro del HUD de Litematica necesitan Fabric Loader 0.15 o más nuevo en el cliente. Con uno anterior sale
el panel propio.

## Instalación

1. Copia el mismo `aqhelper-<versión>.jar` a `mods/` del **servidor** y de cada **cliente** que quiera usarlo.
2. En un jugador o en LAN basta con el cliente, porque el servidor va dentro del juego.

La 1.2 no se entiende con la 1.1 ni con la 1.0: el servidor y los clientes tienen que actualizar a la vez.

La 1.3 y la 1.2 sí se entienden. Un cliente 1.3 en un servidor 1.2 tiene todo menos la pestaña Contar, que lo avisa.

La 1.4 se entiende con la 1.3 y la 1.2. Un cliente 1.4 en un servidor 1.3 tiene todo menos la pestaña Obras, que lo
avisa. Uno 1.3 en un servidor 1.4 funciona como antes, sin descuento.

Quien no tenga el mod puede entrar igual al servidor: el mod no añade bloques ni items y solo envía datos a quien los
pide. Esto sale del código; no se probó con un cliente sin el mod.

Si el cliente tiene el mod y el servidor no, o usan versiones distintas del protocolo, el mod lo dice al intentar usarlo.

## Quién puede hacer qué

| Acción | Quién |
|---|---|
| Crear y borrar zonas | op (nivel 2) |
| Buscar | cualquier jugador con el mod |
| Contar una selección | cualquier jugador con el mod, a 128 bloques o menos |
| Crear un storage temporal | cualquier jugador con el mod, a 128 bloques o menos |
| Borrar un storage temporal | quien lo creó o un op |

En un jugador o en LAN sin trucos activados el anfitrión no es op y no puede crear zonas.

## Registrar zonas

1. Marca el área con la selección de área de Litematica. Varias subregiones cuentan como una sola zona con varias cajas.
2. Escribe `/aqhelper zonas`, o pulsa **Shift + N** y abre la pestaña **Zonas**.
3. Pon un nombre (1 a 32 caracteres) y pulsa **Guardar como hall** o **Guardar como bulk**.

Para borrar una zona, selecciónala en la lista, pulsa **Borrar** y confirma. Puede haber varios halls y varios bulks,
en cualquier dimensión. Una zona admite hasta 256 cajas y 1024 chunks.

Un storage aparte del que también se recoge a mano, como el de una concretera, se registra como un hall con su nombre.
La lista dirá ese nombre cuando haya que ir allí.

Si el bulk tiene dos mitades que sirven a halls distintos, registra una zona bulk por mitad: la lista dirá en cuál está
cada material. El mod no deduce a qué hall sirve cada una. La zona de un hall debe cubrir solo sus cofres: un contenedor
por el que los items solo pasan contaría como cofre vaciado.

![Pestaña Zonas con tres halls en verde, uno llamado concretera, y un bulk en amarillo](docs/img/zonas.png)

## Buscar los materiales de una lista

1. Abre la material list de Litematica.
2. Pulsa **Buscar en storage** (**Storage** si la ventana es pequeña).

![Material list de Litematica con el botón Buscar en storage abajo a la izquierda](docs/img/boton.png)

La pantalla se cierra y aparecen las cajas en el mundo y la lista en pantalla. Se busca lo que muestra la material list:
los materiales ignorados no entran.

- Cada contenedor de un hall con algo de la lista lleva una caja visible a través de las paredes. Un cofre doble es una
  sola caja. Los del bulk no se marcan: solo se cuentan, para decir si queda restock.
- Las etiquetas salen a 8 bloques o menos, 12 como máximo.
- Con un contenedor de un hall abierto, se resaltan los slots que sirven.
- Verde: hay items sueltos. Naranja: solo dentro de shulkers. Amarillo, `en camino`: el cofre se vació y el restock
  llega ahí.
- Cuentan cofres, cofres trampa, barriles, shulkers colocados y, solo en el bulk, hoppers. Las hoppers de un hall no se
  cuentan, porque los items de sus filtros darían resultados falsos.
- La tecla **N** oculta y muestra todo. Se cambia en Opciones, Controles. Con todo oculto el servidor deja de trabajar
  para ese jugador.
- **Quitar lista**, en la pestaña **Buscar** de la ventana del mod, borra la lista y lo que llevas descontado de ella.
  Con una búsqueda encima, ese botón es **Quitar búsqueda** y la lista vuelve.
- **Shift** y esa misma tecla abren la ventana del mod. Agacharse es la misma tecla: agachado, N también abre la ventana.

![Cofre grande abierto con los slots útiles resaltados en verde y los shulkers útiles en naranja](docs/img/slots.png)

## Buscar cualquier item

![Pestaña Buscar con el texto hormigon, los dieciséis hormigones y dos elegidos con fondo verde](docs/img/buscar.png)

1. Escribe `/aqhelper` o pulsa **Shift + N**.
2. Escribe parte del nombre o del id. No importan las mayúsculas ni las tildes: `hormigon` y `fence` funcionan con el
   juego en español.
3. Haz clic en los items que quieras, hasta 512, y pulsa **Buscar en storage** o Enter. Sin ninguno elegido, Enter busca
   el primero de la cuadrícula.

El panel `Búsqueda` dice cuánto hay en los halls y dónde, y las cajas y los slots se marcan igual que con una lista. La
material list queda en pausa: lo que saques se le sigue descontando, y vuelve como estaba al pulsar **Quitar búsqueda**.
Desconectarse también termina la búsqueda.

En ese panel el número es lo que hay en los halls, `hdd11 +2` es el hall que más tiene y en cuántos más hay, y `bulk 64`
dice que solo hay en el bulk. Con varios bulks sale el nombre del que más tiene (`oeste +1 64`), y `en camino a hdd11`
dice que su cofre de ese hall se vació y el bulk lo tiene. Un item que el servidor no conoce sale como `no hay`.

![Panel Búsqueda con cuatro items en los halls, uno solo en el bulk y uno que no hay](docs/img/busqueda.png)

## Contar un storage

1. Marca el storage con la selección de área de Litematica.
2. Pulsa **Shift + N** y abre la pestaña **Contar**.
3. Pulsa el botón **Contar**.

No hace falta ser op ni registrar zonas.

- Cuentan cofres, cofres trampa, barriles, shulkers colocados y hoppers, con lo que haya dentro de los shulkers. Los
  shulkers salen también como un item más de la lista. Un cofre doble es un solo contenedor.
- La columna derecha es el espacio que ocuparía esa cantidad, no cuántos shulkers hay. Está vacía con menos de un stack
  y en los propios shulkers, que no caben dentro de otro.
- `Faltan N chunks`: solo cuentan los chunks cargados a 128 bloques o menos, sin contar la altura. El mod no carga
  ninguno.
- La selección admite hasta 256 cajas y 1024 chunks. El servidor hace un conteo a la vez, por orden de llegada. El
  resultado se conserva hasta que te desconectas.

![Pestaña Contar con la lista de materiales de una quarry, su cantidad y lo que ocuparía en shulkers y stacks](docs/img/contar.png)

## Storage temporal de una litematica

Son cofres compartidos donde varios juntan los materiales de una litematica. Lo que ya está ahí se descuenta de la
material list de todos, para que nadie traiga dos veces lo mismo.

1. Comparte la litematica con Syncmatica.
2. Elígela en Litematica, entre las colocadas.
3. Marca los cofres con la selección de área de Litematica.
4. Pulsa **Shift + N** y abre la pestaña **Obras**.
5. Pulsa **Crear storage temporal**.

Después, cada jugador pulsa **Buscar en storage** una vez en la material list de esa litematica. Si alguien lo crea o lo
borra con la búsqueda en marcha, el descuento aparece o se va solo.

![Pestaña Obras con la litematica Castillo elegida, el botón Crear storage temporal y la obra de Castillo con quién la creó, dónde está y el botón Borrar](docs/img/obras.png)

- Cuentan cofres, cofres trampa, barriles, shulkers colocados y hoppers, con lo que haya dentro de los shulkers.
- Sus cofres no tienen cajas en el mundo ni slots resaltados: el mod no manda a nadie a sacar de ahí.
- Lo que dejas en sus cofres deja de contar como tuyo, así que no se descuenta dos veces. Colocar dentro un shulker lleno
  es lo mismo.
- Lo que otro jugador lleva encima no cuenta hasta que lo deja ahí.
- Admite hasta 256 cajas y 64 chunks. Hay uno por litematica y 32 en todo el servidor. No puede cruzarse con un hall, un
  bulk ni otro storage temporal.
- Se llama como la litematica, sin `.litematic` y recortado a 32 letras. La pestaña Obras enseña todos, con quién los
  creó y dónde están.
- Para cambiar de cofres, bórralo y créalo otra vez. **Borrar** no toca los cofres ni su contenido.
- Sirve para reunir: bórralo antes de empezar a construir.

## Cantidades

`necesario = (multiplicador - 1) * total + faltante - lo que lleva el jugador - lo que hay en la obra`

- Multiplicador, total y faltante son los de la material list. Lo que lleva el jugador incluye el contenido de sus
  shulkers.
- Se calcula al pulsar el botón. Lo que sacas después de un contenedor de una zona queda descontado aunque luego lo
  coloques como bloque. Si lo devuelves a un contenedor de una zona, vuelve a sumar.
- "La obra" es el storage temporal de la litematica. No resta de más: nunca baja de cero.
- Volver a pulsar **Buscar en storage** empieza la cuenta de cero.
- El avance sobrevive a cambiar de dimensión y a reconectar.

## Qué dice la lista

Con el Info HUD de Litematica mostrando la lista que buscaste, el mod añade el estado de cada material a sus filas:

![HUD de la material list de Litematica con el sitio de cada material en verde o naranja y el restock en amarillo](docs/img/litematica.png)

Si ese HUD está apagado o enseña otra lista, sale el panel del mod:

![Panel del mod con el icono, el nombre, la cantidad que falta y el estado de cada material](docs/img/lista.png)

En la pestaña **Opciones** se elige usar siempre el panel, y en cuál de seis posiciones.

| Texto | Color | Significado |
|---|---|---|
| `6 cofres` | verde | Alcanza en el hall. Con varios halls sale el nombre del primero que alcanza él solo. |
| `hdd11 +1` | verde | Ningún hall alcanza solo: el que más tiene, y cuántos más hacen falta. |
| `6 cofres`, `hdd11` | naranja | Lo mismo, pero todo está dentro de shulkers. |
| `vacía hdd11 · faltan 64` | amarillo | No alcanza en los halls y hay en el bulk. Vacía del todo su cofre en ese hall, que es el que más tiene: al quedar vacío pide el restock solo; con un item dentro no. El número es lo que falta además de lo que hay en los halls, y puede ser más de lo que tiene el bulk. |
| `en camino a hdd11` | amarillo | Su cofre en ese hall se vació y hay en el bulk: espera ahí. |
| `bulk 500` | amarillo | En los halls no hay nada. El número es todo lo que hay en el bulk. |
| `oeste 500`, `... (oeste +1)` | amarillo | Con dos o más bulks sale el nombre del que alcanza solo, o el que más tiene y cuántos más hacen falta. |
| `solo 64` | rojo | No alcanza en el hall y el bulk no tiene. El número es lo que hay en el hall. |
| `no hay` | rojo | No hay nada en las zonas. En el panel se resume, también en rojo: `No hay: 23 materiales`. |
| `leyendo` | gris | Todavía no alcanza con lo leído; falta terminar de leer. |
| `sin leer` | gris | No alcanza con lo leído y quedan chunks que no se pudieron leer. |
| `recogido` | gris | Ya lo tienes. En el panel la fila desaparece. |
| `en la obra` | gris | Lo que falta ya está en el storage temporal. En el panel la fila desaparece. |

Si al terminar de leer el storage no alcanza para toda la lista, ni sumando halls y bulks, el chat lo avisa una vez por
lista: `Pregunta en Discord antes de encender granjas u otros mecanismos.`

Líneas sueltas:

| Texto | Significado |
|---|---|
| `leyendo 40 %` | Avance de la primera lectura. |
| `y 11 más · RESTOCK: 3` | El panel muestra 15 materiales; entre los que no caben hay 3 que no alcanzan en los halls y están en el bulk. |
| `Todo recogido` | No queda nada pendiente. |
| `En la obra: 10 944 items` | Lo que se está descontando: de cada material, solo lo que hace falta. Solo en el panel. |
| `· obra` | En el título del HUD de Litematica: se está descontando algo del storage temporal. |
| `chunks sin leer: 3` | Chunks guardados antes de 1.18 o que no se pudieron leer: hay que entrar una vez en ellos. Solo en el panel. |
| `Solo se muestran los 2000 contenedores más cercanos` | Hay más contenedores de hall de los que se marcan. Solo en el panel. |

Una búsqueda admite 512 materiales; si la lista tiene más, se buscan los 512 que más faltan.

## Límites conocidos

- Lo que se mueve durante un conteo puede contarse dos veces o ninguna.
- El conteo no distingue encantamientos ni pociones.
- El color sale de lo que hay en todos los halls juntos. Con varios, una fila verde puede nombrar uno donde ese material
  está solo en shulkers.
- `solo 64` no dice en qué hall está; lo marcan las cajas.
- En una ventana muy pequeña el panel y el HUD de Litematica pueden pisarse. La posición del panel se cambia en Opciones.
- El descuento compara tu inventario con el que tenías al abrir el contenedor, 5 veces por segundo mientras está abierto.
  En ese rato, recoger del suelo un item de la lista lo descuenta, y tirar uno que ya llevabas lo vuelve a sumar.
- Lo que tiras directamente del cofre al suelo no se descuenta.
- Morir en ese momento, o cerrar con el inventario lleno y un stack en el cursor, puede contar como sacado.
- Lo que sacas de un shulker que tú colocaste no se vuelve a descontar, pero después de reconectar ese shulker cuenta
  como storage.
- Los servidores detrás de la misma dirección de proxy comparten el avance guardado.
- Los chunks guardados antes de 1.18 no se pueden leer hasta que alguien entre en ellos.
- Un cofre vacío solo cuenta como vaciado si el mod lo vio antes con algo. Esa memoria se pierde al reiniciar el
  servidor y un minuto después de que termine la última búsqueda de todos los jugadores. Al borrar una zona se pierde
  solo la de esa zona.
- `en camino` se deduce de que el cofre se vació y el bulk tiene ese item. El mod no comprueba que el restock funcione.
- De un contenedor con más de 32 materiales de la lista solo se envían los 32 más abundantes, así que su caja puede
  desaparecer mientras la lista sigue contando el resto.
- Lo que falta nunca pasa de lo que pedía la lista al empezar la búsqueda. Si ya sacaste algo de un material, guardar
  después ese material recién conseguido cuenta como devolverlo, hasta lo sacado: la lista puede pedir de más hasta que
  vuelvas a buscar.
- Con C2ME, si guardar un chunk tarda más de 2 segundos después de descargarse, sus cantidades pueden ser viejas hasta
  que vuelva a cargarse.

Del storage temporal:

- Al construir, lo que sacas de él vuelve a salir como que falta. Por eso se borra antes de empezar.
- Lo que ya estaba en los cofres al crearlo se descuenta dos veces a quien lo hubiera sacado con la búsqueda en marcha,
  hasta que pulse otra vez **Buscar en storage**.
- Romper un shulker colocado en la obra cuenta como que falta hasta que lo pongas otra vez.
- Quien lo crea sobre los cofres de otro puede ver después, desde lejos, cuánto hay de los materiales de esa litematica.
  Para crearlo tuvo que estar al lado, y su nombre sale en la lista.
- El servidor no comprueba que la litematica siga en Syncmatica. Si alguien la borra allí, el storage temporal queda en
  la lista hasta que lo borren. Si la comparte otra vez, hay que crear otro.
- Con `autoCollectMaterialListItem` de TweakerMore encendido, abrir un cofre de la obra saca de él lo que aún falte.
  Apágalo al dejar materiales.
- Con multiplicador mayor que 1, el HUD de Litematica escribe el total sin descontar nada. El panel del mod sí descuenta.
- Con "hide available" encendido, un material que la obra llegó a cubrir no vuelve al HUD de Litematica hasta que
  refrescas su lista.
- Los números de Litematica cambian hasta 2 segundos después.
- Una búsqueda guardada con la 1.3 no sabe de qué litematica es: pulsa otra vez **Buscar en storage**.
- Un servidor sin halls ni bulks no deja buscar, así que tampoco descuenta.

## Dónde se guardan los archivos

| Dónde | Archivo |
|---|---|
| Servidor | `<mundo>/aq-helper/zones.json`: las zonas |
| Servidor | `<mundo>/aq-helper/sites.json`: los storages temporales |
| Cliente | `config/aqhelper/progress`: lista y avance de cada servidor y cuenta |
| Cliente | `config/aqhelper/options.json`: las opciones |

El índice del storage solo está en memoria y se rehace con la siguiente búsqueda. La memoria de los cofres vaciados
también está solo ahí, y no se puede rehacer.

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

Conteo de los mismos 2000 cofres dobles:

| | primero | siguiente |
|---|---|---|
| Duración, en ticks | 127 (6 s) | 126 (6 s) |
| Mediana por tick | 0,14 ms | 0,12 ms |
| Percentil 99 | 0,56 ms | 0,52 ms |
| Tick máximo | 1,2 ms | 0,7 ms |

Con hoppers en marcha, medido aparte con Lithium y C2ME y con 1000 barriles quietos en la misma zona:

| | 500 hoppers | 1000 hoppers |
|---|---|---|
| Conteo, en ticks | 25 | 40 |
| Primera lectura de una búsqueda, en ticks | 107 (5 s) | 117 (6 s) |

Justo después de arrancar el servidor, con 500 hoppers, son 52 y 241 ticks. En la 1.2 esa primera lectura no terminaba en
12 s. Mientras dura, un cambio tarda en verse hasta 100 ticks (5 s).

Con una obra de 64 chunks, con un cofre doble en cada uno, al lado de los 2000 cofres dobles. Medido con la 1.4, un solo
item por shulker y sin otro juego abierto, así que no se compara con las tablas de arriba. Son dos ejecuciones de seis
búsquedas cada una; se da el menor y el mayor valor:

| | primera, sin obra | primera, con obra | siguientes, sin obra | siguientes, con obra |
|---|---|---|---|---|
| Primera lectura, en ticks (máximo aceptado: 1200) | 393 a 398 | 392 a 399 | 129 a 192 | 133 a 208 |
| Mediana por tick mientras lee | 0,32 ms | 0,32 ms | 0,27 a 0,31 ms | 0,27 a 0,31 ms |
| Percentil 99 mientras lee | 2,0 a 2,5 ms | 2,0 a 3,9 ms | 0,37 a 0,43 ms | 0,34 a 1,30 ms |
| Percentil 99 de todos los ticks | 1,2 a 1,3 ms | 1,1 a 1,4 ms | 0,39 a 0,54 ms | 0,38 a 0,61 ms |
| Tick máximo | 3,6 a 4,5 ms | 7,6 a 14,1 ms | 0,4 a 0,7 ms | 0,5 a 1,4 ms |
| Ticks de más de 1 ms | 17 de 1008 | 17 de 1009 | 0 de 2757 | 3 de 2803 |
| Cambio visto en, como mucho (tope: 40 ticks, 2 s) | 18 | 19 | 20 | 22 |

Esos 3 ticks eran menos de 0,6 ms del mod y el resto, el hilo del servidor esperando una CPU libre. El de 14,1 ms
coincidió con el recolector de basura. La 1.3, medida igual y sin obra, da lo mismo que la 1.4: percentil 99 mientras
lee de 0,38 a 0,54 ms en las búsquedas siguientes.

### Cliente

GTX 1050 con otro juego abierto. Frame medio, con el render apagado y encendido:

| | Apagado | Encendido |
|---|---|---|
| 500 cajas, 12 etiquetas y una fila en el panel | 2,01 ms | 2,20 ms |
| Lo mismo, recién cargado el mundo | 3,14 ms | 4,30 ms |

De eso, el código del mod mide 0,09 ms por frame en la primera fila y 0,15 ms en la segunda.

Con Sodium, Iris y los demás mods de la lista de abajo, y una lista de 9 materiales, el código del mod tarda por frame:
0,08 a 0,10 ms en las cajas y 0,04 ms en el panel, o 0,004 ms si los estados van en el HUD de Litematica. La pestaña
Buscar, con 308 iconos a la vista, no cambia el frame medio: 2,8 ms abierta y 2,9 ms cerrada.

## Probado y sin probar

Probado con la 1.4: tests unitarios y de juego, también con Lithium y C2ME, y el cliente real con Litematica 0.15.4,
malilib 0.16.3 y Syncmatica 0.3.11 en un servidor dedicado de pruebas:

- Dos clientes a la vez con la misma litematica: lo que entra o sale de la obra cambia el número en los dos.
- Crear la obra sin ser op, borrarla quien la creó o un op, y las dos cosas con la búsqueda en marcha.
- Sacar del hall y dejar en la obra, en un cofre y como shulker colocado: descuenta una sola vez.
- El descuento en el panel, y en el HUD y la pantalla de Litematica. También con "hide available" y con multiplicador 2,
  con los límites de arriba.
- La obra sigue ahí después de reiniciar el servidor.
- A través de Velocity 3.4.0 sin forwarding: la lista de obras llega al entrar y la búsqueda descuenta.
- Un cliente 1.3 en un servidor 1.4 y un cliente 1.4 en uno 1.3: los dos conectan y buscan, sin descuento.
- Un cliente sin Syncmatica: busca como siempre, y la pestaña Obras dice que la litematica no está compartida.
- La pestaña Obras en 1920x1080 y en una ventana de 320 px de ancho.
- El `.jar` compilado arranca con esos mods y entra en el servidor. Lo demás se probó con el código de desarrollo.

Probado con la 1.3: tests unitarios y de juego, y el cliente real con Litematica 0.15.4 y malilib 0.16.3:

- Contar en un jugador, y sin ser op en un servidor dedicado sin otros mods.
- Un cliente 1.3 en un servidor dedicado 1.2 y un cliente 1.2 en uno 1.3: los dos conectan y buscan.

Probado con la 1.1: tests unitarios y de juego, y el cliente real en un jugador:

- Con Litematica 0.15.4 y malilib 0.16.3.
- Con esos dos y Sodium 0.5.13, Iris 1.7.6 sin shaders, Indium 1.0.36, Accelerated Rendering 1.0.8, TweakerMore 3.31.0,
  MasaGadget 4.0.395, Litemoretica 1.2.5 y Mod Menu 7.2.2.
- Sin Litematica: la ventana abre y se puede buscar cualquier item.

Probado con la 1.0 y no repetido con la 1.1:

- A través de Velocity 3.4.0 sin forwarding, delante de un mundo abierto por otro cliente.
- Con un jugador sin op, que puede buscar y al que se le niega guardar y borrar zonas.
- Con dos jugadores buscando a la vez.
- Las mediciones del servidor.

Los tests de juego del servidor pasan con Lithium 0.11.4 y C2ME 0.2.0+alpha.11.18 puestos a la vez. Con C2ME,
`chunkWaitingToUnloadIsReadFromMemory` termina sin hacer nada, porque el chunk se descarga en el acto y no se puede
montar el caso.

**Sin probar:**

- El storage temporal con más de dos jugadores a la vez, y con TweakerMore y los demás mods de la lista de arriba.
- Un servidor dedicado con otros mods o con varios jugadores.
- Un proxy con varios servidores o con forwarding, y otros proxies.
- Shaders.
- Un cliente sin el mod.
- Fabric Loader anterior a 0.19.3.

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
./gradlew runGametest -Pbench=site     # con una obra de 64 chunks al lado
```

El resultado sale en las líneas `AQ-Helper bench:` del log. Los tiempos dependen del equipo y de lo que esté ejecutando.
La tarea termina como fallida cuando el percentil 99 pasa de 1 ms, como en 3 de las 5 ejecuciones de las dos primeras
tablas. Con el equipo cargado puede fallar aunque el mod tarde lo mismo. La fila "Cambio visto en, como mucho" sale de 5 cambios por búsqueda. El envío del resultado no está en las cifras por tick.

### Con otros mods de servidor

Copia sus jars a `run-compat/mods/` y ejecuta `./gradlew runGametest -Pcompat`.

## Versiones y licencia

GitHub Actions ejecuta `./gradlew build` en los push a `main` y a ramas `mc-*`, y en los pull request. Los push a esas
ramas publican además una release con el jar, si `mod_version` de `gradle.properties` todavía no tiene una. Licencia MIT,
ver `LICENSE`.
