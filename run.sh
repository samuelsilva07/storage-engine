#!/usr/bin/env bash
# run.sh - ponto de entrada do Storage Engine (Java)
# Uso: ./run.sh --data-dir CAMINHO --input CAMINHO --output CAMINHO
#
# O App atual e interativo (le o caminho do .jsonl pelo stdin) e grava as
# respostas em data/engineResponse.jsonl (caminho relativo ao diretorio atual).
# Este script adapta isso ao contrato da disciplina SEM alterar o codigo Java:
#   - cria um diretorio de trabalho temporario;
#   - aponta "data/" desse diretorio para o --data-dir (persistencia entre execucoes);
#   - expoe o --input como input.jsonl e envia esse caminho pelo stdin;
#   - copia data/engineResponse.jsonl para o --output ao final.

set -euo pipefail

DATA_DIR=""
INPUT=""
OUTPUT=""

usage() {
  echo "Uso: $0 --data-dir CAMINHO --input CAMINHO --output CAMINHO" >&2
}

while [[ $# -gt 0 ]]; do
  case "$1" in
    --data-dir)   DATA_DIR="${2:-}"; shift 2 ;;
    --data-dir=*) DATA_DIR="${1#*=}"; shift ;;
    --input)      INPUT="${2:-}"; shift 2 ;;
    --input=*)    INPUT="${1#*=}"; shift ;;
    --output)     OUTPUT="${2:-}"; shift 2 ;;
    --output=*)   OUTPUT="${1#*=}"; shift ;;
    -h|--help)    usage; exit 0 ;;
    *) echo "Erro: argumento desconhecido '$1'" >&2; usage; exit 2 ;;
  esac
done

if [[ -z "$DATA_DIR" || -z "$INPUT" || -z "$OUTPUT" ]]; then
  echo "Erro: --data-dir, --input e --output sao obrigatorios." >&2
  usage
  exit 2
fi

if [[ ! -f "$INPUT" ]]; then
  echo "Erro: arquivo de entrada nao encontrado: $INPUT" >&2
  exit 2
fi

command -v javac >/dev/null 2>&1 || { echo "Erro: javac nao encontrado (instale um JDK 17+)." >&2; exit 3; }
command -v java  >/dev/null 2>&1 || { echo "Erro: java nao encontrado." >&2; exit 3; }

# Caminhos absolutos (antes de mudar de diretorio)
SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
mkdir -p "$DATA_DIR"
DATA_DIR="$(cd "$DATA_DIR" && pwd)"
INPUT="$(cd "$(dirname "$INPUT")" && pwd)/$(basename "$INPUT")"
mkdir -p "$(dirname "$OUTPUT")"
OUTPUT="$(cd "$(dirname "$OUTPUT")" && pwd)/$(basename "$OUTPUT")"

# ---------- Classpath: localizacao do Gson ----------
# Ordem de busca (o jar NAO precisa ir no zip):
#   1. variavel de ambiente GSON_JAR
#   2. lib/ ao lado do run.sh (ignora *-sources.jar e *-javadoc.jar)
#   3. pacote do sistema: sudo apt install libgoogle-gson-java  (/usr/share/java/gson*.jar)
#   4. cache do Maven (~/.m2)
#   5. download unico do Maven Central para ~/.cache/storage-engine
GSON_VERSION="2.10.1"
find_jar() {
  find "$@" -name 'gson*.jar' -not -name '*-sources.jar' -not -name '*-javadoc.jar' \
    -print 2>/dev/null | sort -V | tail -n 1
}

GSON_PATH=""
if [[ -n "${GSON_JAR:-}" && -f "$GSON_JAR" ]]; then
  GSON_PATH="$GSON_JAR"
fi
[[ -z "$GSON_PATH" && -d "$SCRIPT_DIR/lib" ]] && GSON_PATH="$(find_jar "$SCRIPT_DIR/lib")"
[[ -z "$GSON_PATH" && -d /usr/share/java ]]   && GSON_PATH="$(find_jar /usr/share/java)"
[[ -z "$GSON_PATH" && -d "$HOME/.m2" ]]       && GSON_PATH="$(find_jar "$HOME/.m2")"
if [[ -z "$GSON_PATH" ]]; then
  CACHE_DIR="$HOME/.cache/storage-engine"
  CACHED="$CACHE_DIR/gson-$GSON_VERSION.jar"
  if [[ ! -f "$CACHED" ]]; then
    mkdir -p "$CACHE_DIR"
    URL="https://repo1.maven.org/maven2/com/google/code/gson/gson/$GSON_VERSION/gson-$GSON_VERSION.jar"
    echo "Gson nao encontrado; tentando baixar $URL" >&2
    if command -v curl >/dev/null 2>&1; then
      curl -fsSL -o "$CACHED" "$URL" || rm -f "$CACHED"
    elif command -v wget >/dev/null 2>&1; then
      wget -q -O "$CACHED" "$URL" || rm -f "$CACHED"
    fi
  fi
  [[ -f "$CACHED" ]] && GSON_PATH="$CACHED"
fi

if [[ -z "$GSON_PATH" ]]; then
  echo "Erro: biblioteca Gson nao encontrada. Instale com: sudo apt install libgoogle-gson-java" >&2
  echo "      ou defina GSON_JAR=/caminho/para/gson.jar (veja o README)." >&2
  exit 3
fi
LIB_CP="$GSON_PATH"

# ---------- Compilacao ----------
BUILD_DIR="$SCRIPT_DIR/build"
rm -rf "$BUILD_DIR"
mkdir -p "$BUILD_DIR"

SOURCES_FILE="$(mktemp)"
find "$SCRIPT_DIR" -name '*.java' -not -path "$BUILD_DIR/*" -not -path "*/src/test/*" > "$SOURCES_FILE"
if [[ ! -s "$SOURCES_FILE" ]]; then
  echo "Erro: nenhum arquivo .java encontrado em $SCRIPT_DIR" >&2
  rm -f "$SOURCES_FILE"
  exit 3
fi
if ! javac -encoding UTF-8 -cp "$LIB_CP" -d "$BUILD_DIR" @"$SOURCES_FILE"; then
  echo "Erro: falha na compilacao." >&2
  rm -f "$SOURCES_FILE"
  exit 3
fi
rm -f "$SOURCES_FILE"

# ---------- Diretorio de trabalho temporario ----------
WORK_DIR="$(mktemp -d)"
trap 'rm -rf "$WORK_DIR"' EXIT

ln -s "$DATA_DIR" "$WORK_DIR/data"
ln -s "$INPUT" "$WORK_DIR/input.jsonl"

# ---------- Execucao ----------
# O App pede o caminho do .jsonl no stdin; enviamos input.jsonl (extensao exigida).
(
  cd "$WORK_DIR"
  echo "input.jsonl" | java -cp "$BUILD_DIR:$LIB_CP" Main
) >&2

RESPONSE="$DATA_DIR/engineResponse.jsonl"
if [[ ! -f "$RESPONSE" ]]; then
  echo "Erro: a engine nao gerou $RESPONSE" >&2
  exit 4
fi
cp "$RESPONSE" "$OUTPUT"
