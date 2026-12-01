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
