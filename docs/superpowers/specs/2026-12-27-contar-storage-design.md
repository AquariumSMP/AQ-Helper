# AQ-Helper 1.3: contar un storage

Fecha: 2026-12-27. Estado: aprobado por el usuario el 2026-12-27.

Amplía `2026-12-26-aq-helper-design.md` y `2026-12-27-ui-y-busqueda-design.md`, que siguen valiendo en lo que aquí no cambia. Las decisiones marcadas **[usuario]** las tomó el usuario; las marcadas **[propuesta]** son del autor y se pueden corregir.

## Para qué

**[usuario]** Un jugador del SMP pidió saber cuántos materiales hay en un storage, por ejemplo el de una quarry. Hoy el mod solo dice cuánto hay de lo que se busca, y solo en las zonas que registró un op.

**[usuario]** Lo usa cualquier jugador con su storage, sin ser op.

## Formas consideradas

1. **[usuario] Elegida: contar la selección estando allí.** No se guarda nada. Minecraft no sabe de quién es un cofre, y quien está al lado ya puede abrirlo, así que contar de cerca no enseña nada nuevo.
2. Que cada jugador guarde sus storages y los cuente desde lejos. Es más trabajo y permite vigilar a distancia el storage de otro. La 1 se puede ampliar a esta más adelante.
3. Que un op registre los storages. Descartada: el usuario quiere que lo haga cualquiera.

## Qué ve el jugador

Una pestaña **Contar**, entre Buscar y Zonas:

```
[ Buscar ] [ Contar ] [ Zonas ] [ Opciones ]

Selección · cajas: 1, chunks: 12
[               Contar               ]

▣ Cobblestone    1 204 000   696 shulkers + 21 stacks
▣ Deepslate        830 500   480 shulkers + 17 stacks
▣ Diamond            2 310   1 shulker + 9 stacks
▣ Redstone              40

412 contenedores · 23 materiales · 2 049 317 items
Faltan 3 chunks: acércate y vuelve a contar.
```

- Marca la zona con la selección de Litematica, como al registrar una zona. Sin Litematica o sin selección, la pestaña lo dice y el botón queda apagado.
- La lista va de más a menos y se desplaza con la rueda.
- La columna derecha es lo que ocuparía esa cantidad, redondeada al stack más cercano. No es cuántos shulkers hay. Con menos de un stack queda vacía, y también en los propios shulkers, que no caben dentro de otro.
- Es una foto del momento: para actualizar se pulsa otra vez. El resultado se conserva al cerrar la ventana y se borra al salir del servidor.

## Reglas

- **[propuesta]** Cuentan los mismos contenedores que en un bulk: cofres, cofres trampa, barriles, shulkers colocados y hoppers, con lo que haya dentro de los shulkers. Los shulkers salen también como un item más de la lista.
- **[propuesta]** Un cofre doble cuenta como un contenedor. Si la selección solo coge una mitad, cuentan solo los items de esa mitad.
- **[propuesta]** Solo entran los chunks de la selección que están cargados y a 128 bloques o menos del jugador, sin contar la altura. Lo comprueba el servidor. Los demás se suman en la línea "Faltan N chunks". El mod nunca carga chunks.
- Los topes de la selección son los de una zona: 256 cajas y 1024 chunks. Si se pasa, el servidor lo dice y no cuenta.
- No toca las zonas, las búsquedas ni las cajas del mundo, y no hace falta que haya zonas registradas.

## Coste en el servidor

- Usa el mismo presupuesto de 0,3 ms por tick que las búsquedas. Si hay las dos cosas a la vez, se reparten el tick y ninguna espera a que acabe la otra.
- Los shulkers se abren fuera del hilo del servidor, como ahora.
- Cada contenedor se lee una sola vez y no se vuelve a leer si cambia mientras tanto. Así el conteo termina aunque haya hoppers en marcha, y lo que se mueva durante esos segundos puede contarse dos veces o ninguna. La lectura de las búsquedas no sirve tal cual: con 500 hoppers en marcha no terminó en 10 s (medido el 2026-12-27).
- Un conteo a la vez en todo el servidor, por orden de llegada. Cada jugador tiene como mucho uno, con un segundo entre peticiones; pedir otro sustituye al anterior y desconectarse lo cancela.
- Estimación: la primera lectura de 2000 cofres dobles llenos de shulkers tarda entre 11 y 13 s (tabla del README), así que 412 cofres dobles tardarían unos 3 s. Medido después: 2000 en 6 s, así que 412 serían poco más de 1 s.

## Arreglo aparte: la primera lectura de las búsquedas

**[usuario]** Entra también en la 1.3. Con 500 hoppers en marcha o más, la primera lectura de una zona no terminaba, ni en hall ni en bulk: los contenedores que cambian iban siempre antes que los que faltan por leer. Con 500 hoppers y 1000 cofres quietos, a los 12 s solo se habían leído 10 de los quietos.

Ahora se turnan, uno y uno. Medido el 2026-12-27 con Lithium y C2ME, a 20 ticks por segundo y con 1000 cofres quietos: 107 ticks con 500 hoppers y 117 con 1000, y 241 justo después de arrancar el servidor.

El coste es que, con tantas hoppers y mientras dura esa primera lectura, un cambio tarda en verse hasta unos 100 ticks. Antes eran hasta 58, así que el tope de 40 ticks ya no se cumplía en ese caso.

## Versiones

Son dos canales nuevos y ningún paquete cambia, así que el protocolo sigue en 3. Un cliente 1.2 funciona con un servidor 1.3. Un cliente 1.3 en un servidor 1.2 tiene todo menos esta pestaña, que lo avisa.

## Fuera de alcance

- Contar desde lejos, guardar storages o ver cómo cambian con el tiempo.
- Exportar o copiar la lista, filtrarla, y mostrarla en el HUD.
- Distinguir encantamientos o pociones: se cuenta por id de item.

## Lo que decide quien lo construya

Los nombres de clases y paquetes, cómo se reparte el tick con las búsquedas, y las medidas exactas de la pestaña en ventanas pequeñas.

## Pruebas

- Unidad: la conversión a shulkers y stacks (también con items que se apilan de 16 en 16 o no se apilan), ida y vuelta de los paquetes, y los topes.
- En el juego: cuenta cofre, cofre doble una sola vez, hopper y shulker dentro de la selección, y nada de fuera; un chunk lejano o sin cargar sale como faltante y sigue sin cargarse; funciona sin ser op y con una búsqueda en marcha. También con Lithium y C2ME.
- Medición con 2000 cofres dobles, con el mismo objetivo de siempre: percentil 99 por debajo de 1 ms por tick. Las búsquedas de hoy no siempre lo cumplen (tabla del README), así que se compara con ellas.
- Medición con 500 y 1000 hoppers en marcha: el conteo tiene que terminar.
- Cliente real: la pestaña en 1920x1080 y en una ventana pequeña.
