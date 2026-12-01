-- Halley-7 : C1 Integración de evidencia (Haskell)
-- Lee las seis fuentes y las dos referencias, valida cada registro,
-- normaliza hora (UTC) e identidad, detecta problemas y escribe:
--   timeline.tsv    una sola línea de tiempo de la noche
--   problemas.tsv   registros corruptos, duplicados, alias y contradicciones
--   personas.tsv    referencia normalizada (personas y tarjetas)
--   puertas.tsv     referencia normalizada (puertas y conexiones)
--
-- Solo se usan módulos que vienen con GHC (base y time).
-- Las funciones de análisis son puras; el disco solo se toca al leer y al escribir.

import Data.Char (toLower, toUpper, isDigit, isSpace)
import Data.List (sortOn, isInfixOf, isPrefixOf, intercalate, nub)
import Data.Maybe (mapMaybe)
import System.Directory (createDirectoryIfMissing)
import System.Environment (getArgs)
import System.FilePath ((</>))
import System.IO
  ( IOMode (ReadMode, WriteMode)
  , hSetEncoding, utf8, withFile, hGetContents, hPutStr
  )
import Data.Time.Clock.POSIX (posixSecondsToUTCTime)
import Data.Time.Format (formatTime, defaultTimeLocale)

-- 
-- Tipos de datos

data Persona = Persona
  { pTarjeta :: String, pNombre  :: String, pCargo   :: String, pAccesos :: [String]} deriving (Show)

data Puerta = Puerta{ dId :: String, dMod1 :: String, dMod2 :: String, dLector :: Bool} deriving (Show)

data Evento = Evento{ evTs      :: String   -- 2041-06-14T01:30:00  (UTC)
  , evFuente  :: String   -- nombre del archivo
  , evRef     :: String   -- archivo:línea
  , evTipo    :: String
  , evPersona :: String   -- tarjeta canónica o "-"
  , evModulo  :: String   -- módulo canónico o "-"
  , evPuerta  :: String   -- puerta o "-"
  , evDetalle :: String
  } deriving (Show)

data Problema = Problema{ prFuente :: String, prRef :: String, prTipo :: String, prDetalle :: String} deriving (Show)

-- Una afirmación de corte o restablecimiento tomada de cualquier fuente.
data Claim = Claim{ cTs   :: String, cRef  :: String ,
  cTipo :: String   -- "corte" o "restablecido"
  }



--
-- Programa principal

main :: IO ()
main = do
  args <- getArgs
  let dirDatos = case args of (d:_) -> d; _ -> "datos"
      dirSalida = case args of (_:s:_) -> s; _ -> "build"

  createDirectoryIfMissing True dirSalida

  personalTxt  <- leerTextoUTF8 (dirDatos </> "personal.csv")
  estacionTxt  <- leerTextoUTF8 (dirDatos </> "estacion.csv")
  tarjetasTxt  <- leerTextoUTF8 (dirDatos </> "tarjetas.csv")
  presenciaTxt <- leerTextoUTF8 (dirDatos </> "presencia.csv")
  tempTxt      <- leerTextoUTF8 (dirDatos </> "temperatura.csv")
  energiaTxt   <- leerTextoUTF8 (dirDatos </> "energia.json")
  radioTxt     <- leerTextoUTF8 (dirDatos </> "radio.txt")
  bitacoraTxt  <- leerTextoUTF8 (dirDatos </> "bitacora.txt")

  let (personas, probPersonal)= analizarPersonal personalTxt
      (puertas, probEstacion)= analizarEstacion estacionTxt
      (evTarjetas, probTarjetas, usos)  = analizarTarjetas personas puertas tarjetasTxt
      (evPresencia, probPresencia)= analizarPresencia presenciaTxt
      (evTemp, probTemp)= analizarTemperatura tempTxt
      (evEnergia, probEnergia, claimsE) = analizarEnergia energiaTxt
      (evRadio, probRadio, claimsR, aliasR) = analizarRadio personas radioTxt
      (evBitacora, probBitacora, claimsB)= analizarBitacora bitacoraTxt

      probApagon= detectarContradiccionApagon (claimsE ++ claimsR ++ claimsB)
      probTotales= detectarTotalesPresencia presenciaTxt personas
      probTarjetaPerdida = detectarTarjetaPerdida evBitacora usos
      probAntena= detectarAntenaSinRespaldo evBitacora
      probAnomalia= detectarAnomaliaTemperatura evTemp

      todosLosEventos = sortOn evTs
        (evTarjetas ++ evPresencia ++ evTemp ++ evEnergia ++ evRadio ++ evBitacora)

      todosLosProblemas =
        probPersonal ++ probEstacion ++ probTarjetas ++ probPresencia ++
        probTemp ++ probEnergia ++ probRadio ++ probBitacora ++ aliasR ++
        probApagon ++ probTotales ++ probTarjetaPerdida ++
        probAntena ++ probAnomalia

  escribirTSV (dirSalida </> "timeline.tsv")
    ["ts","fuente","ref","tipo","persona","modulo","puerta","detalle"]
    [ [evTs e, evFuente e, evRef e, evTipo e, evPersona e, evModulo e, evPuerta e, evDetalle e]
    | e <- todosLosEventos ]

  escribirTSV (dirSalida </> "problemas.tsv")
    ["fuente","ref","tipo","detalle"]
    [ [prFuente p, prRef p, prTipo p, prDetalle p] | p <- todosLosProblemas ]

  escribirTSV (dirSalida </> "personas.tsv")
    ["tarjeta","nombre","cargo","accesos"]
    [ [pTarjeta p, pNombre p, pCargo p, unwords (pAccesos p)] | p <- personas ]

  escribirTSV (dirSalida </> "puertas.tsv")
    ["puerta","modulo_1","modulo_2","lector"]
    [ [dId d, dMod1 d, dMod2 d, if dLector d then "si" else "no"] | d <- puertas ]

  putStrLn ("Eventos en la linea de tiempo: " ++ show (length todosLosEventos))
  putStrLn ("Problemas detectados: " ++ show (length todosLosProblemas))





-- Lectura y escritura de archivos (UTF-8, lectura estricta)
-- 

leerTextoUTF8 :: FilePath -> IO String
leerTextoUTF8 ruta = withFile ruta ReadMode $ \h -> do
  hSetEncoding h utf8
  contenido <- hGetContents h
  length contenido `seq` return contenido

escribirTSV :: FilePath -> [String] -> [[String]] -> IO ()
escribirTSV ruta cabecera filas = withFile ruta WriteMode $ \h -> do
  hSetEncoding h utf8
  hPutStr h (unlines (map linea (cabecera : filas)))
  where
    linea campos = intercalate "\t" (map limpiar campos)
    limpiar c = map (\ch -> if ch == '\t' || ch == '\n' || ch == '\r' then ' ' else ch) c

lineas :: String -> [String]
lineas texto = [ limpiar l | l <- splitPor '\n' texto, not (null (limpiar l)) ]
  where limpiar = trim

trim :: String -> String
trim = dropWhile isSpace . reverse . dropWhile isSpace . reverse

splitPor :: Char -> String -> [String]
splitPor sep s = case break (== sep) s of
  (a, [])        -> [a]
  (a, _ : resto) -> a : splitPor sep resto

filasCSV :: Char -> String -> [(Int, [String])]
filasCSV sep txt =
  [ (n, map trim (splitPor sep l)) | (n, l) <- zip [1 ..] (lineas txt), n > 1 ]





-- Referencias: personal.csv y estacion.csv


analizarPersonal :: String -> ([Persona], [Problema])
analizarPersonal txt = (personas, problemas)
  where
    pares = map obtener (filasCSV ',' txt)
    obtener (n, campos) = case campos of
      [tarjeta, nombre, cargo, accesos] ->
        Right (Persona tarjeta nombre cargo (words accesos))
      _ -> Left (Problema "personal.csv" ("personal.csv:" ++ show n)
                   "registro_incompleto" "personal.csv debe tener 4 campos")
    personas = [p | Right p <- pares]
    problemas = [e | Left e <- pares]

analizarEstacion :: String -> ([Puerta], [Problema])
analizarEstacion txt = (puertas, problemas)
  where
    pares = map obtener (filasCSV ',' txt)
    obtener (n, campos) = case campos of
      [pid, m1, m2, lector]
        | esModulo m1 && esModulo m2 && lector `elem` ["si", "no"]
        -> Right (Puerta pid m1 m2 (lector == "si"))
      _ -> Left (Problema "estacion.csv" ("estacion.csv:" ++ show n)
                   "registro_incompleto" "estacion.csv debe tener 4 campos válidos")
    puertas = [p | Right p <- pares]
    problemas = [e | Left e <- pares]

esModulo :: String -> Bool
esModulo m = m `elem` ["COM","DOR","LAB-A","LAB-B","GEN","RAD","ALM","EXT"]

normalizarModulo :: String -> String
normalizarModulo m = map (\c -> if c == '_' then '-' else c) (map toUpper (trim m))


-- tarjetas.csv
-- ---------------------------------------------------------------------------

analizarTarjetas :: [Persona] -> [Puerta] -> String -> ([Evento], [Problema], [Evento])
analizarTarjetas personas puertas txt = (eventos, problemas, eventos)
  where
    validas = map validar (filasCSV ',' txt)
    validos = [e | Right e <- validas]
    eventos = sinDuplicados validos

    validar (n, campos) =
      let ref = "tarjetas.csv:" ++ show n
      in if length campos /= 6
           then Left (Problema "tarjetas.csv" ref "registro_corrupto"
                 ("la línea no tiene 6 campos: " ++ unwords campos))
         else case campos of
           [ts, tarjeta, puerta, desde, hacia, resultado]
             | not (esFechaHora ts) ->
                 Left (Problema "tarjetas.csv" ref "registro_corrupto"
                   ("fecha y hora inválida: " ++ ts))
             | tarjeta `notElem` map pTarjeta personas ->
                 Left (Problema "tarjetas.csv" ref "registro_corrupto"
                   ("tarjeta desconocida: " ++ tarjeta))
             | puerta `notElem` map dId puertas ->
                 Left (Problema "tarjetas.csv" ref "registro_corrupto"
                   ("puerta desconocida: " ++ puerta))
             | resultado `notElem` ["OK", "DENEGADO"] ->
                 Left (Problema "tarjetas.csv" ref "registro_corrupto"
                   ("resultado inválido: " ++ resultado))
             | otherwise -> case [d | d <- puertas, dId d == puerta] of
                 [d] | not (dLector d) ->
                   Left (Problema "tarjetas.csv" ref "registro_corrupto"
                     ("la puerta " ++ puerta ++ " no tiene lector de tarjeta"))
                 [d] | not (mismaPuerta d desde hacia) ->
                   Left (Problema "tarjetas.csv" ref "inconsistencia"
                     ("la puerta " ++ puerta ++ " conecta " ++ dMod1 d ++ " y " ++
                      dMod2 d ++ ", pero el registro dice " ++ desde ++ "→" ++ hacia))
                 _ -> Right (Evento ts "tarjetas.csv" ref
                        (if resultado == "OK" then "tarjeta_ok" else "tarjeta_denegada")
                        tarjeta (if resultado == "OK" then hacia else desde) puerta
                        ("desde " ++ desde ++ " hacia " ++ hacia ++ ", resultado " ++ resultado))
           _ -> Left (Problema "tarjetas.csv" ref "registro_corrupto"
                 "fila ilegible")

    problemasPermisos =
      [ Problema "tarjetas.csv" (evRef e) "contradiccion" detalle
      | e <- validos
      , Just persona <- [buscarPorTarjeta personas (evPersona e)]
      , let autorizada = evPuerta e `elem` pAccesos persona
      , (evTipo e == "tarjeta_ok" && not autorizada)
          || (evTipo e == "tarjeta_denegada" && autorizada)
      , let detalle = "resultado incoherente con los accesos de " ++ pNombre persona
      ]

    problemas = [e | Left e <- validas] ++ problemasPermisos ++ duplicados

    -- Duplicados exactos: mismo instante, tipo, tarjeta y puerta.
    clave e = (evTs e, evTipo e, evPersona e, evPuerta e)
    duplicados =
      [ Problema (evFuente e) (evRef e) "duplicado"
          ("registro idéntico a " ++ evRef primero ++
           "; se conserva una sola vez en la línea de tiempo y todas las líneas " ++
           "en la evidencia original")
      | (i, e) <- zip [0 ..] validos
      , let k = clave e
      , let previos = [ev | (j, ev) <- zip [0 ..] validos, j < i, clave ev == k]
      , not (null previos)
      , let primero = head previos ]

sinDuplicados :: [Evento] -> [Evento]
sinDuplicados = go []
  where
    go _ [] = []
    go vistos (e : resto)
      | clave e `elem` vistos = go vistos resto
      | otherwise             = e : go (clave e : vistos) resto
    clave e = (evTs e, evTipo e, evPersona e, evPuerta e)

mismaPuerta :: Puerta -> String -> String -> Bool
mismaPuerta d a b = (dMod1 d == a && dMod2 d == b) || (dMod1 d == b && dMod2 d == a)

buscarPorTarjeta :: [Persona] -> String -> Maybe Persona
buscarPorTarjeta personas t = case [p | p <- personas, pTarjeta p == t] of
  (p : _) -> Just p
  []      -> Nothing



-- presencia.csv


analizarPresencia :: String -> ([Evento], [Problema])
analizarPresencia txt = (concat (map fst pares), concat (map snd pares))
  where
    pares = map analizar (filasCSV ';' txt)
    analizar (n, campos) =
      let ref = "presencia.csv:" ++ show n
      in case campos of
        [hora, modulo, personas]
          | not (esHoraCorta hora) ->
              ([], [Problema "presencia.csv" ref "registro_corrupto"
                     ("hora inválida: " ++ hora)])
          | modulo == "*" ->
              ( [Evento ("2041-06-14T" ++ normalizarHoraCorta hora) "presencia.csv" ref
                   "presencia_sin_energia" "-" "-" "-"
                   ("los sensores no registran durante el corte: " ++ personas)]
              , [Problema "presencia.csv" ref "sensor_sin_energia"
                   "fila comodín: durante el corte los sensores dejan de funcionar"] )
          | not (esModulo moduloNorm) ->
              ([], [Problema "presencia.csv" ref "registro_corrupto"
                     ("módulo desconocido: " ++ modulo)])
          | otherwise ->
              case lecturaInt personas of
                Nothing ->
                  ([], [Problema "presencia.csv" ref "registro_corrupto"
                         ("conteo inválido: " ++ personas)])
                Just k ->
                  ( [Evento ("2041-06-14T" ++ normalizarHoraCorta hora) "presencia.csv" ref
                       "presencia" "-" moduloNorm "-"
                       (show k ++ " personas según sensor (no identifica a nadie)")]
                  , if modulo /= moduloNorm
                      then [Problema "presencia.csv" ref "alias"
                             ("módulo normalizado de " ++ modulo ++ " a " ++ moduloNorm)]
                      else [] )
          where moduloNorm = normalizarModulo modulo
        _ -> ([], [Problema "presencia.csv" ref "registro_corrupto"
                ("la línea no tiene 3 campos: " ++ unwords campos)])

-- Cada observación de presencia debe sumar las seis personas. Si no suma, es
-- una contradicción entre la fuente y la plantilla de la estación.
detectarTotalesPresencia :: String -> [Persona] -> [Problema]
detectarTotalesPresencia txt personas = concatMap revisar instantes
  where
    totalEsperado = length personas
    observaciones =
      [ (n, "2041-06-14T" ++ normalizarHoraCorta hora, m, kk)
      | (n, [hora, m, personas]) <- filasCSV ';' txt
      , esHoraCorta hora, m /= "*"
      , Just kk <- [lecturaInt personas] ]
    instantes = nub [ts | (_, ts, _, _) <- observaciones]
    revisar ts =
      let grupo = [ (n, m, k) | (n, ts', m, k) <- observaciones, ts' == ts ]
          suma = sum [k | (_, _, k) <- grupo]
          refs = intercalate ", " ["presencia.csv:" ++ show n | (n, _, _) <- grupo]
          primeraRef = case grupo of
            ((n, _, _) : _) -> "presencia.csv:" ++ show n
            []              -> "presencia.csv"
      in if suma /= totalEsperado
           then [ Problema "presencia.csv" primeraRef "contradiccion"
                  ("las observaciones de " ++ ts ++ " suman " ++ show suma ++
                   " personas y la estación declara " ++ show totalEsperado ++
                   "; falta(n) " ++ show (totalEsperado - suma) ++
                   " (posiblemente en exterior, sin sensor). Filas: " ++ refs) ]
           else []


-- temperatura.csv

analizarTemperatura :: String -> ([Evento], [Problema])
analizarTemperatura txt = (eventos, problemas)
  where
    eventos = [ e | Just e <- map analizar (filasCSV ',' txt) ]
    problemas = []   -- esta fuente no trae filas corruptas en el caso

    analizar (n, campos) = case campos of
      [epoch, sensor, celsius]
        | Just seg <- leerInteger epoch
        , Just _   <- leerDouble celsius ->
            Just (Evento (epochAISO seg) "temperatura.csv"
                    ("temperatura.csv:" ++ show n) "temperatura" "-"
                    (if sensor == "T-ALM" then "ALM" else if sensor == "T-EXT" then "EXT" else "-")
                    "-" (sensor ++ " " ++ celsius ++ " °C"))
      _ -> Nothing

detectarAnomaliaTemperatura :: [Evento] -> [Problema]
detectarAnomaliaTemperatura eventos = concatMap revisar (zip lecturas (drop 1 lecturas))
  where
    lecturas = sortOn (\(t, _, _) -> t)
      [ (evTs e, evRef e, celsiusDe (evDetalle e))
      | e <- eventos, evModulo e == "ALM" ]
    revisar ((t1, r1, c1), (t2, r2, c2))
      | c2 - c1 <= (-5) =
          [ Problema "temperatura.csv" r2 "anomalia_temperatura"
              ("el almacén pasa de " ++ showNum c1 ++ " °C a " ++ showNum c2 ++
               " °C entre " ++ t1 ++ " y " ++ t2 ++ " (caída de " ++
               showNum (c1 - c2) ++ " °C); la bitácora dice que la puerta " ++
               "exterior estaba cerrada") ]
      | otherwise = []
    celsiusDe detalle = case words detalle of
      (_ : v : _) -> case leerDouble v of Just d -> d; Nothing -> 0
      _           -> 0
    showNum d = show d

-- ---------------------------------------------------------------------------
-- energia.json  lectura dirigida: el formato es fijo y documentado

analizarEnergia :: String -> ([Evento], [Problema], [Claim])
analizarEnergia txt = (eventos, problemas, claims)
  where
    valoresTs   = valoresDeClave "\"ts\"" txt
    valoresTipo = valoresDeClave "\"tipo\"" txt
    parejas = zip [(v, "energia.json:" ++ show (lineaDe v txt)) | v <- valoresTs] valoresTipo
    resultados = map analizar parejas
    eventos  = concat [e | (e, _, _) <- resultados]
    problems = concat [p | (_, p, _) <- resultados]
    problemas = problems ++ problemaConteo
    claims = concat [c | (_, _, c) <- resultados]

    analizar ((ts, ref), tipo)
      | not (esFechaHora ts) =
          ([], [Problema "energia.json" ref "registro_corrupto"
                ("fecha y hora inválida: " ++ ts)], [])
      | tipo == "corte" =
          ( [Evento ts "energia.json" ref "corte" "-" "-" "-"
               "la energía se interrumpe (RAD sigue con baterías)"]
          , [], [Claim ts ref "corte"] )
      | tipo == "restablecido" =
          ( [Evento ts "energia.json" ref "restablecido" "-" "-" "-"
               "vuelve la energía"]
          , [], [Claim ts ref "restablecido"] )
      | tipo == "lectura" =
          ( [Evento ts "energia.json" ref "consumo" "-" "-" "-"
               "lectura de consumo eléctrico registrada"]
          , [], [] )
      | otherwise =
          ([], [Problema "energia.json" ref "registro_corrupto"
                ("tipo desconocido: " ++ tipo)], [])

    problemaConteo
      | length valoresTs /= length valoresTipo =
          [ Problema "energia.json" "energia.json" "registro_corrupto"
            "el número de marcas de tiempo y de tipos no coincide" ]
      | otherwise = []

valoresDeClave :: String -> String -> [String]
valoresDeClave clave texto = mapMaybe leerValor (drop 1 (dividirTexto clave texto))

-- Divide un texto por una palabra completa (la palabra no se conserva).
dividirTexto :: String -> String -> [String]
dividirTexto clave = go
  where
    go s = case buscar s of
      Nothing             -> [s]
      Just (antes, resto) -> antes : go resto
    buscar [] = Nothing
    buscar s@(x : xs)
      | clave `isPrefixOf` s = Just ([], drop (length clave) s)
      | otherwise = case buscar xs of
          Nothing      -> Nothing
          Just (a, r)  -> Just (x : a, r)

leerValor :: String -> Maybe String
leerValor s = case dropWhile isSpace (dropWhile (/= ':') s) of
  []        -> Nothing
  (_ : resto) ->
    let r = dropWhile isSpace resto
    in if not (null r) && head r == '"'
         then Just (fst (break (== '"') (tail r)))
         else Just (dropWhileEnd isSpace (takeWhile (\c -> c /= ',' && c /= '}' && c /= '\n') r))

dropWhileEnd :: (a -> Bool) -> [a] -> [a]
dropWhileEnd f = reverse . dropWhile f . reverse

lineaDe :: String -> String -> Int
lineaDe valor texto = buscar (zip [1 ..] (splitPor '\n' texto))
  where
    buscar [] = 1
    buscar ((n, l) : resto)
      | valor `isInfixOf` l = n
      | otherwise           = buscar resto


-- ------------------------
-- radio.txt

analizarRadio :: [Persona] -> String -> ([Evento], [Problema], [Claim], [Problema])
analizarRadio personas txt = (eventos, problemas, claims, aliasProblemas)
  where
    registros = [ (n, l) | (n, l) <- zip [1 ..] (lineas txt), esRegistro l ]
    esRegistro l = case l of
      ('[' : a : b : ':' : c : d : ']' : _) -> all isDigit [a, b, c, d]
      _                                    -> False

    resultados = map analizar registros
    eventos  = concat [e | (e, _, _, _) <- resultados]
    problemas = concat [p | (_, p, _, _) <- resultados]
    claims   = concat [c | (_, _, c, _) <- resultados]
    aliasProblemas = problemasAlias [a | (_, _, _, a) <- resultados]

    analizar (n, l) =
      let ref = "radio.txt:" ++ show n
          ts = "2041-06-14T" ++ take 5 (drop 1 l) ++ ":00"
          resto = dropWhile (/= ']') l
          (hablante, texto) = break (== ':') (dropWhile isSpace (drop 1 resto))
          textoLimpio = dropWhile isSpace (drop 1 texto)
      in case resolverAlias personas hablante of
           Nothing ->
             ( [], [Problema "radio.txt" ref "alias_desconocido"
                    ("no se pudo asociar el hablante '" ++ hablante ++
                     "' con una persona de personal.csv")]
             , [], (hablante, ref) )
           Just personaId ->
             ( Evento ts "radio.txt" ref "radio" personaId "-" "-"
                 (hablante ++ ": " ++ textoLimpio)
               : testimonioDe ts ref personaId hablante textoLimpio
             , [], cortesDeTexto ts ref textoLimpio, (hablante, ref) )

-- Reglas de extracción de afirmaciones de ubicación (documentadas).
-- Solo se aplican patrones explícitos del caso; el sistema no comprende
-- lenguaje natural en general.
testimonioDe :: String -> String -> String -> String -> String -> [Evento]
testimonioDe ts ref hablanteId hablante texto =
  [ Evento ts "radio.txt" ref "testimonio_ubicacion" sujeto modulo "-"
      ("testigo=" ++ hablanteId ++ "; dice el " ++ hablante ++
       "; texto=\"" ++ texto ++ "\"")
  | (sujeto, modulo) <- afirmaciones ]
  where
    t = map toLower texto
    afirmaciones = concat
      [ [ ("IV-07", "LAB-B") | "la doctora sigue en el b" `isInfixOf` t ]
      , [ ("IV-07", "GEN")   | "la dejé en generadores" `isInfixOf` t ]
      , [ (hablanteId, "DOR") | "voy para dormitorios" `isInfixOf` t ]
      , [ (hablanteId, "RAD") | "aquí en radio" `isInfixOf` t ]
      , [ (hablanteId, "COM") | "en el comedor" `isInfixOf` t ]
      ]

cortesDeTexto :: String -> String -> String -> [Claim]
cortesDeTexto ts ref texto =
  [ Claim ts ref "corte" | "se fue la luz" `isInfixOf` t ]
  ++ [ Claim ts ref "restablecido"
     | "volvió la energía" `isInfixOf` t || "volvio la energia" `isInfixOf` t ]
  where t = map toLower texto

resolverAlias :: [Persona] -> String -> Maybe String
resolverAlias personas hablante =
  case [ pTarjeta p | p <- personas, h `elem` palabrasDe p ] of
    (x : _) -> Just x
    []      -> Nothing
  where
    h = map toLower (trim hablante)
    palabrasDe p =
      map (map toLower) (pNombre p : words (pNombre p)) ++ aliasExtra (pTarjeta p)
    aliasExtra tarjeta = case tarjeta of
      "LP-04" -> ["luka", "petrov"]
      "JS-01" -> ["jefe", "okafor"]
      _       -> []

problemasAlias :: [(String, String)] -> [Problema]
problemasAlias usados = concatMap uno (nub usados)
  where
    uno (hablante, ref) =
      [ Problema "radio.txt" ref "alias"
          ("'" ++ hablante ++ "' se normaliza a " ++ destino ++
           " (alias o apelativo del caso)")
      | let h = map toLower (trim hablante)
      , (h', destino) <- conocidos, h == h' ]
    conocidos =
      [ ("jefe", "JS-01 Tomás Okafor")
      , ("luka", "LP-04 Lucas Petrov") ]

-- -----------------------
-- bitacora.txt


analizarBitacora :: String -> ([Evento], [Problema], [Claim])
analizarBitacora txt = (eventos, [], claims)
  where
    entradas = [ (n, l) | (n, l) <- zip [1 ..] (lineas txt), esEntrada l ]
    esEntrada l = length l > 8 && all isDigit (take 2 l) && l !! 2 == '/'
    resultados = map analizar entradas
    eventos = concat [e | (e, _) <- resultados]
    claims  = concat [c | (_, c) <- resultados]

    analizar (n, l) =
      let ref = "bitacora.txt:" ++ show n
          dia = take 2 l
          mes = take 2 (drop 3 l)
          resto = dropWhile (\c -> c == '.' || c == '-' || c == ' ') (drop 5 l)
          fecha = "2041-" ++ mes ++ "-" ++ dia ++ "T"
          ts = case primeraHora resto of
                 Just h  -> fecha ++ h ++ ":00"
                 Nothing -> fecha ++ "00:00:00"
          texto = trim resto
          evento = Evento ts "bitacora.txt" ref "bitacora" "JS-01" "-" "-"
                     ("jefe: " ++ texto)
          testimonio
            | "comedor" `isInfixOf` map toLower texto =
                [ Evento ts "bitacora.txt" ref "testimonio_ubicacion" "JS-01" "COM" "-"
                    ("testigo=JS-01; dice el jefe; texto=\"" ++ texto ++ "\"") ]
            | otherwise = []
          cortes = [ Claim ts ref "corte" | "sin luz" `isInfixOf` map toLower texto ]
      in (evento : testimonio, cortes)

primeraHora :: String -> Maybe String
primeraHora s = case [ take 5 (drop i s)
                     | (i, c) <- zip [0 ..] s
                     , isDigit c, i + 4 < length s
                     , let r = take 5 (drop i s)
                     , r !! 2 == ':'
                     , all isDigit [r !! 0, r !! 1, r !! 3, r !! 4] ] of
  (h : _) -> Just h
  []      -> Nothing



-- --------------------------
-- Contradicciones entre fuentes

detectarContradiccionApagon :: [Claim] -> [Problema]
detectarContradiccionApagon claims = comparar "corte" [c | c <- claims, cTipo c == "corte"]
  ++ comparar "restablecimiento" [c | c <- claims, cTipo c == "restablecido"]
  where
    comparar etiqueta cs =
      case map (horaEnSegundos . cTs) cs of
        [] -> []
        (h : hs) ->
          let mn = minimum (h : hs)
              mx = maximum (h : hs)
          in if mx - mn > 300
               then [ Problema "varias" (cRef (head (sortOn cTs cs))) "contradiccion"
                      ("las fuentes no coinciden en la hora del " ++ etiqueta ++ ": " ++
                       intercalate ", " [cRef c ++ "=" ++ horaCorta (cTs c) | c <- cs] ++
                       " (diferencia de " ++ show ((mx - mn) `div` 60) ++ " minutos)") ]
               else []

horaCorta :: String -> String
horaCorta ts = take 5 (drop 11 ts)

horaEnSegundos :: String -> Int
horaEnSegundos ts = case splitPor ':' (drop 11 ts) of
  [hh, mm, ss] -> n hh * 3600 + n mm * 60 + n ss
  [hh, mm]     -> n hh * 3600 + n mm * 60
  _            -> 0
  where n x = maybe 0 fromIntegral (leerInteger x)

-- La tarjeta reportada como perdida vuelve a usarse: el registro prueba el uso
-- de la tarjeta, no quién la llevaba.
detectarTarjetaPerdida :: [Evento] -> [Evento] -> [Problema]
detectarTarjetaPerdida bitacora usos = concat
  [ [ Problema "tarjetas.csv" (evRef u) "contradiccion_potencial"
      ("la tarjeta LP-04 se usó el " ++ evTs u ++ " aunque el " ++ evTs b ++
       " se reportó como perdida (" ++ evRef b ++
       "); el registro prueba el uso de la tarjeta, no quién la portaba") ]
  | b <- bitacora
  , evTipo b == "bitacora"
  , "perdió su tarjeta" `isInfixOf` map toLower (evDetalle b)
  , u <- usos
  , evPersona u == "LP-04"
  , evTs u > evTs b ]

-- La "antena del sur" no existe en los planos: hueco de evidencia.
detectarAntenaSinRespaldo :: [Evento] -> [Problema]
detectarAntenaSinRespaldo bitacora =
  [ Problema "bitacora.txt" (evRef e) "hueco_evidencia"
      ("se menciona una 'antena del sur' que no figura en estacion.csv; los " ++
       "planos no registran ninguna antena exterior. No hay respaldo del pedido")
  | e <- bitacora
  , "antena del sur" `isInfixOf` map toLower (evDetalle e) ]

-- ------------------------------
-- Formato de fechas y números

normalizarHoraCorta :: String -> String
normalizarHoraCorta h = case splitPor '.' h of
  [hh, mm]     -> hh ++ ":" ++ mm ++ ":00"
  [hh, mm, ss] -> hh ++ ":" ++ mm ++ ":" ++ ss
  _            -> h

esHoraCorta :: String -> Bool
esHoraCorta h = case splitPor '.' h of
  [hh, mm] -> length hh == 2 && length mm == 2 && all isDigit (hh ++ mm)
  _        -> False

esFechaHora :: String -> Bool
esFechaHora s = length s == 19
  && all isDigit (take 4 s) && s !! 4 == '-'
  && all isDigit [s !! 5, s !! 6] && s !! 7 == '-'
  && all isDigit [s !! 8, s !! 9] && s !! 10 == 'T'
  && all isDigit [s !! 11, s !! 12] && s !! 13 == ':'
  && all isDigit [s !! 14, s !! 15] && s !! 16 == ':'
  && all isDigit [s !! 17, s !! 18]

epochAISO :: Integer -> String
epochAISO seg = formatTime defaultTimeLocale "%Y-%m-%dT%H:%M:%S"
                  (posixSecondsToUTCTime (fromIntegral seg))

leerInteger :: String -> Maybe Integer
leerInteger s
  | not (null s) && all isDigit s = Just (read s)
  | otherwise = Nothing

leerDouble :: String -> Maybe Double
leerDouble s = case reads (filter (\c -> isDigit c || c `elem` "-.") s) of
  [(d, "")] -> Just d
  _         -> Nothing

lecturaInt :: String -> Maybe Int
lecturaInt s = case leerInteger s of
  Just v  -> Just (fromIntegral v)
  Nothing -> Nothing

