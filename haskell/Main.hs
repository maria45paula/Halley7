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

