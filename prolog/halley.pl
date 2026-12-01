% Halley-7 : C2 Respuestas a los investigadores (Prolog)
%
% Este archivo SOLO contiene reglas; los hechos (personas, puertas, usos de
% tarjeta, presencia, testimonios, cortes y temperaturas) los exporta Java
% desde la base de datos a un archivo de hechos y se consultan junto con este.
%
% Se invoca así (lo hace Java):
%   swipl -q -g "consult('prolog/halley.pl'),consult('build/hechos.pl'),halley_go" -t halt -- Tipo Arg1 Arg2 Arg3
%
% Salida por pantalla, una línea por dato:
%   ESTADO   si | no | no_se_puede_saber
%   RESUMEN  texto para el investigador
%   EVID     id_evidencia   referencia   descripción breve
%
% Regla de honestidad del caso:
%   - Una tarjeta usada prueba el uso de la tarjeta, NO quién la portaba.
%   - El sensor de presencia cuenta personas, NO las identifica.
%   - Sin registro no se puede afirmar nada: se responde "no_se_puede_saber".

:- set_prolog_flag(encoding, utf8).

% ---------------------------------------------------------------------------
% Punto de entrada
% ---------------------------------------------------------------------------

halley_go :-
    current_prolog_flag(argv, Argv),
    (   Argv = [Tipo, A1, A2, A3] -> despachar(Tipo, A1, A2, A3)
    ;   Argv = [Tipo, A1, A2]     -> despachar(Tipo, A1, A2, '')
    ;   Argv = [Tipo, A1]         -> despachar(Tipo, A1, '', '')
    ;   responder_desconocida('faltan parametros en la consulta')
    ),
    halt(0).

despachar('quien_pudo_estar', Modulo, T1, T2) :-
    !, quien_pudo_estar(Modulo, T1, T2).
despachar('donde_pudo_estar', Persona, Hora, _) :-
    !, donde_pudo_estar(Persona, Hora).
despachar('recorrido_posible', Origen, Destino, Minutos) :-
    !, recorrido_posible(Origen, Destino, Minutos).
despachar('pudo_usar_tarjeta', Persona, Puerta, Hora) :-
    !, pudo_usar_tarjeta(Persona, Puerta, Hora).
despachar(Tipo, _, _, _) :-
    atom_concat('tipo de consulta no reconocido: ', Tipo, Msg),
    responder_desconocida(Msg).

responder_desconocida(Mensaje) :-
    estado(no_se_puede_saber),
    resumen(Mensaje),
    resumen('El sistema no afirma nada que la evidencia no permita afirmar.').

% ---------------------------------------------------------------------------
% Salida
% ---------------------------------------------------------------------------

estado(E)  :- format('ESTADO\t~w~n', [E]).
resumen(R) :- format('RESUMEN\t~w~n', [R]).
mostrar_ev(Id) :-
    (   evidencia(Id, Ref, Desc) ->
        format('EVID\t~w\t~w\t~w~n', [Id, Ref, Desc])
    ;   true
    ).

% ---------------------------------------------------------------------------
% Utilidades
% ---------------------------------------------------------------------------

modulo_existe(M) :-
    M \== '',
    (   puerta(_, M, _, _, _)
    ;   puerta(_, _, M, _, _)
    ).

persona_existe(P) :- persona(P, _, _, _).

dentro(Ts, T1, T2) :- Ts @>= T1, Ts @=< T2.

% Hora "HH:MM:SS" dentro de un instante ISO -> segundos del día.
seg(Ts, S) :-
    sub_atom(Ts, 11, 2, _, H),
    sub_atom(Ts, 14, 2, _, M),
    sub_atom(Ts, 17, 2, _, Se),
    atom_number(H, HH), atom_number(M, MM), atom_number(Se, SS),
    S is HH * 3600 + MM * 60 + SS.

hay_corte_en(T) :-
    corte(_, Ini, _, Fin), T @>= Ini, T @=< Fin.

corte_interseca(T1, T2) :-
    corte(_, Ini, _, Fin), T1 @=< Fin, T2 @>= Ini.

% ---------------------------------------------------------------------------
% Quién pudo estar en un módulo durante un intervalo
% ---------------------------------------------------------------------------

quien_pudo_estar(Modulo, T1, T2) :-
    (   modulo_existe(Modulo) ->
        calcular_quien(Modulo, T1, T2)
    ;   estado(no_se_puede_saber),
        resumen('El módulo indicado no existe en estacion.csv.'),
        resumen('No se puede responder con la evidencia disponible.')
    ).

calcular_quien(Modulo, T1, T2) :-
    findall(uso(Ts, Tarjeta, Puerta, Desde, Hacia, Id),
        (   tarjeta_uso(Id, Ts, Tarjeta, Puerta, Desde, Hacia, 'OK'),
            dentro(Ts, T1, T2),
            ( Desde == Modulo ; Hacia == Modulo )
        ), Usos),
    findall(test(Ts, Persona, Testigo, Id),
        (   testimonio(Id, Ts, Persona, Modulo, Testigo),
            dentro(Ts, T1, T2)
        ), Testimonios),
    findall(pres(Ts, N, Id),
        (   presencia(Id, Ts, Modulo, N),
            dentro(Ts, T1, T2)
        ), Presencias),
    findall(N, member(pres(_, N, _), Presencias), Cantidades),
    sum_list(Cantidades, TotalPresencia),
    (   corte_interseca(T1, T2) -> HayCorte = si ; HayCorte = no ),
    decidir_quien(Modulo, Usos, Testimonios, Presencias, TotalPresencia, HayCorte).

decidir_quien(Modulo, Usos, Testimonios, Presencias, TotalPresencia, HayCorte) :-
    (   ( Usos \== [] ; Testimonios \== [] ) ->
        estado(si),
        resumen('Hay registros que permiten afirmar POSIBILIDADES, no certezas.'),
        narrar_quien(Modulo, Usos, Testimonios, Presencias, TotalPresencia)
    ;   Presencias \== [], TotalPresencia =:= 0 ->
        estado(no),
        resumen('El sensor de presencia marcó 0 personas en ese módulo dentro del intervalo.'),
        resumen('Nadie pudo estar allí en el instante de la observación.'),
        forall(member(pres(_, _, IdP), Presencias), mostrar_ev(IdP))
    ;   Presencias \== [] ->
        estado(si),
        resumen('El sensor de presencia contó personas en el módulo, pero no las identifica.'),
        narrar_quien(Modulo, Usos, Testimonios, Presencias, TotalPresencia)
    ;   HayCorte == si ->
        estado(no_se_puede_saber),
        resumen('El intervalo coincide con un corte de energía: los lectores y sensores no registraron.'),
        resumen('La evidencia no permite afirmar quién estuvo en el módulo.'),
        forall(corte(IdI, Ini, IdF, Fin), (mostrar_ev(IdI), mostrar_ev(IdF),
               format('RESUMEN\tcorte de ~w a ~w~n', [Ini, Fin])))
    ;   estado(no_se_puede_saber),
        resumen('No hay observaciones de presencia ni usos de tarjeta en ese intervalo.'),
        resumen('La evidencia no cubre ese momento; no se puede afirmar quién estuvo.')
    ).

narrar_quien(Modulo, Usos, Testimonios, Presencias, TotalPresencia) :-
    (   Usos \== [] ->
        forall(member(uso(Ts, Tarjeta, Puerta, Desde, Hacia, Id), Usos),
            (   mostrar_ev(Id),
                format('RESUMEN\tla tarjeta ~w cruzó ~w en ~w (~w -> ~w); el registro prueba el uso de la tarjeta, no quién la llevaba~n',
                       [Tarjeta, Puerta, Ts, Desde, Hacia])
            ))
    ;   true ),
    (   Testimonios \== [] ->
        forall(member(test(Ts, Persona, Testigo, Id), Testimonios),
            (   mostrar_ev(Id),
                format('RESUMEN\t~w afirma que ~w estuvo en ~w hacia ~w (testimonio)~n',
                       [Testigo, Persona, Modulo, Ts])
            ))
    ;   true ),
    (   Presencias \== [] ->
        forall(member(pres(Ts, N, Id), Presencias),
            (   mostrar_ev(Id),
                format('RESUMEN\tsensor de presencia en ~w a las ~w: ~w persona(s), sin identidad~n',
                       [Modulo, Ts, N])
            )),
        format('RESUMEN\ttotal observado en el intervalo: ~w persona(s) (sin identidad)~n',
               [TotalPresencia])
    ;   true ).

% ---------------------------------------------------------------------------
% Dónde pudo estar una persona a una hora dada
% ---------------------------------------------------------------------------

donde_pudo_estar(Persona, Hora) :-
    (   persona_existe(Persona) ->
        calcular_donde(Persona, Hora)
    ;   estado(no_se_puede_saber),
        resumen('La persona indicada no figura en personal.csv.'),
        resumen('No se puede responder con la evidencia disponible.')
    ).

calcular_donde(Persona, Hora) :-
    persona(Persona, Nombre, _, EvPersona),
    findall(Ts-Hacia-Puerta-Id,
        (   tarjeta_uso(Id, Ts, Persona, Puerta, _, Hacia, 'OK'),
            Ts @=< Hora
        ), Usos0),
    sort(0, @>, Usos0, Usos),
    findall(Ts-Modulo-Testigo-Id,
        (   testimonio(Id, Ts, Persona, Modulo, Testigo),
            Ts @=< Hora
        ), Test0),
    sort(0, @>, Test0, Testimonios),
    (   hay_corte_en(Hora) -> EnCorte = si ; EnCorte = no ),
    decidir_donde(Persona, Nombre, Persona, EvPersona, Usos, Testimonios, EnCorte).

decidir_donde(Persona, Nombre, Tarjeta, EvPersona, Usos, Testimonios, EnCorte) :-
    (   Usos = [Ts-UltimoModulo-Puerta-Id | _] ->
        estado(si),
        mostrar_ev(Id),
        mostrar_ev(EvPersona),
        format('RESUMEN\tel último registro de la tarjeta ~w (~w) la sitúa saliendo por ~w hacia ~w a las ~w~n',
               [Tarjeta, Nombre, Puerta, UltimoModulo, Ts]),
        resumen('Es una POSIBILIDAD: el registro prueba el uso de la tarjeta, no quién la portaba.'),
        (   Testimonios = [TsT-ModT-Testigo-IdT | _] ->
            mostrar_ev(IdT),
            format('RESUMEN\tademás, ~w declara que ~w estuvo en ~w hacia ~w~n',
                   [Testigo, Persona, ModT, TsT])
        ;   true ),
        (   EnCorte == si ->
            resumen('La hora consultada cae dentro de un corte: lectores y sensores no registraron en ese lapso.')
        ;   true )
    ;   Testimonios = [TsT-ModT-Testigo-IdT | _] ->
        estado(si),
        mostrar_ev(IdT),
        format('RESUMEN\tno hay usos de tarjeta previos; ~w declara que ~w estuvo en ~w hacia ~w~n',
               [Testigo, Persona, ModT, TsT]),
        resumen('Es un testimonio; el sistema no puede confirmarlo con registros automáticos.')
    ;   EnCorte == si ->
        estado(no_se_puede_saber),
        resumen('No hay registros de esa persona antes de la hora indicada.'),
        resumen('La hora cae dentro de un corte: los lectores y sensores no registraron.'),
        forall(corte(IdI, Ini, IdF, Fin), (mostrar_ev(IdI), mostrar_ev(IdF),
               format('RESUMEN\tcorte de ~w a ~w~n', [Ini, Fin])))
    ;   estado(no_se_puede_saber),
        resumen('No hay usos de tarjeta ni testimonios que ubiquen a esa persona a esa hora.'),
        resumen('La evidencia no permite afirmar dónde estaba.')
    ).

% ---------------------------------------------------------------------------
% ¿Era posible un recorrido en cierto tiempo?
% ---------------------------------------------------------------------------

recorrido_posible(Origen, Destino, Minutos) :-
    (   modulo_existe(Origen), modulo_existe(Destino), atom_number(Minutos, Limite) ->
        calcular_recorrido(Origen, Destino, Limite)
    ;   estado(no_se_puede_saber),
        resumen('El origen, el destino o los minutos indicados no son válidos.'),
        resumen('Use módulos de estacion.csv (COM, DOR, LAB-A, LAB-B, GEN, RAD, ALM, EXT).')
    ).

calcular_recorrido(Origen, Destino, Limite) :-
    findall(Ruta, camino(Origen, Destino, [Origen], Ruta), Rutas),
    (   Rutas == [] ->
        estado(no),
        resumen('No existe un recorrido entre esos módulos con las puertas de estacion.csv.')
    ;   Rutas = [_ | _],
        formar_pares(Rutas, Pares),
        sort(1, @=<, Pares, [Mejor | _]),
        Mejor = NumTramos-RutaBuena,
        Tiempo is NumTramos * 2,
        (   Tiempo =< Limite ->
            estado(si),
            format('RESUMEN\trecorrido posible en ~w minutos (se necesitan ~w)~n', [Limite, Tiempo])
        ;   estado(no),
            format('RESUMEN\tno es posible en ~w minutos: el recorrido más corto tarda ~w~n',
                   [Limite, Tiempo])
        ),
        format('RESUMEN\truta: ~w~n', [RutaBuena]),
        citar_puertas(RutaBuena)
    ).

% Todos los caminos simples (sin repetir módulos): la búsqueda termina aunque
% el anillo tenga ciclos, porque se llevan los módulos ya visitados.
camino(A, A, _, [A]).
camino(A, B, Visitados, [A | Resto]) :-
    vecino(A, Siguiente),
    \+ memberchk(Siguiente, Visitados),
    camino(Siguiente, B, [Siguiente | Visitados], Resto).

vecino(A, B) :- puerta(_, A, B, _, _).
vecino(A, B) :- puerta(_, B, A, _, _).

formar_pares(Rutas, Pares) :-
    findall(Pasos-Ruta,
        ( member(Ruta, Rutas), length(Ruta, N), Pasos is N - 1 ),
        Pares).

% Cita la evidencia (estacion.csv) de cada puerta usada en la ruta.
citar_puertas([_]).
citar_puertas([A, B | Resto]) :-
    (   puerta(_, A, B, _, Id) -> mostrar_ev(Id)
    ;   puerta(_, B, A, _, Id) -> mostrar_ev(Id)
    ;   true ),
    citar_puertas([B | Resto]).

% ---------------------------------------------------------------------------
% ¿Pudo una persona usar una tarjeta en una puerta a una hora?
% ---------------------------------------------------------------------------

pudo_usar_tarjeta(Persona, Puerta, Hora) :-
    (   persona_existe(Persona), puerta_existe(Puerta) ->
        calcular_tarjeta(Persona, Puerta, Hora)
    ;   estado(no_se_puede_saber),
        resumen('La persona o la puerta indicadas no existen en las referencias.'),
        resumen('No se puede responder con la evidencia disponible.')
    ).

puerta_existe(P) :- puerta(P, _, _, _, _).

calcular_tarjeta(Persona, Puerta, Hora) :-
    persona(Persona, Nombre, _, EvPersona),
    puerta(Puerta, _, _, Lector, EvPuerta),
    mostrar_ev(EvPersona),
    mostrar_ev(EvPuerta),
    (   Lector == 'no' ->
        estado(no_se_puede_saber),
        format('RESUMEN\tla puerta ~w no tiene lector de tarjeta: no deja registro~n', [Puerta]),
        resumen('No se puede saber si hubo un uso; use otra pregunta o revise la evidencia.')
    ;   acceso(Persona, Puerta, EvAcceso) ->
        autorizada(Persona, Nombre, Puerta, EvAcceso, Hora)
    ;   estado(no),
        format('RESUMEN\tla tarjeta ~w de ~w NO está autorizada en la puerta ~w~n',
               [Persona, Nombre, Puerta]),
        resumen('Si alguien la usara allí, el lector registraría DENEGADO.')
    ).

autorizada(Persona, Nombre, Puerta, EvAcceso, Hora) :-
    mostrar_ev(EvAcceso),
    format('RESUMEN\tla tarjeta ~w de ~w está autorizada en la puerta ~w~n',
           [Persona, Nombre, Puerta]),
    findall(Ts-Resultado-Id,
        (   tarjeta_uso(Id, Ts, Persona, Puerta, _, _, Resultado),
            cerca(Ts, Hora)
        ), Usos),
    (   Usos = [TsU-ResU-IdU | _] ->
        (   ResU == 'OK' -> estado(si) ; estado(no) ),
        mostrar_ev(IdU),
        format('RESUMEN\tregistro de uso cercano a la hora: ~w en ~w~n', [TsU, ResU]),
        (   ResU == 'OK' ->
            resumen('La tarjeta pudo abrir la puerta y existe registro de ese uso.'),
            resumen('No se puede afirmar quién la portaba: la tarjeta no identifica a la persona.')
        ;   resumen('El lector registró un intento DENEGADO en ese momento.')
        )
    ;   estado(no_se_puede_saber),
        resumen('No hay registro de esa tarjeta en esa puerta cerca de la hora indicada.'),
        resumen('Pudo ocurrir durante un corte o la tarjeta no se usó; la evidencia no permite afirmarlo.')
    ).

cerca(Ts, Hora) :-
    seg(Ts, A), seg(Hora, B),
    D is A - B, DA is abs(D), DA =< 300.
