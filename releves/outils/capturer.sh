#!/usr/bin/env bash
# Capture les relevés des étapes A0, A3, A4 et A7 du TP 4 dans releves/A0, A3, A4 et A7.
#
#   bash releves/outils/capturer.sh A0 /chemin/vers/bonjour-grpc
#   bash releves/outils/capturer.sh A3
#   bash releves/outils/capturer.sh A4
#   bash releves/outils/capturer.sh A7
#   bash releves/outils/capturer.sh A7-type     (complète A7 : changement de type d'un champ)
#
# Le script lance et arrête lui-même les processus nécessaires. Les hôtels emploient des bases
# temporaires : celles de source/donnees/ ne sont ni lues ni modifiées.
# Prérequis : les trois JAR construits (mvn clean package), Python 3 ; Maven et un JDK pour A0 et A7.
set -u

OUTILS="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
RELEVES="$(dirname "$OUTILS")"
SOURCE="$(dirname "$RELEVES")/source"
TEMP="$(mktemp -d /tmp/releves-tp4.XXXXXX)" || exit 1
VENV="$HOME/.venv-releves"
MVN="${MVN:-mvn}"
PIDS=()

HOTEL=hai704i.hotel.v1.Hotel
SEJOUR='"sejour":{"arrivee":{"year":2027,"month":1,"day":15},"depart":{"year":2027,"month":1,"day":18},"personnes":2}'
CLIENT='"client":{"nom":"Lovelace","prenom":"Ada"}'

erreur() { echo "ERREUR : $*" >&2; exit 1; }

arreter() { kill "$1" 2>/dev/null; wait "$1" 2>/dev/null; }

arreter_tout() {
  local p
  for p in "${PIDS[@]:-}"; do [ -n "$p" ] && arreter "$p"; done
  PIDS=()
}
trap 'arreter_tout; rm -rf "${TEMP:?}"' EXIT

ouvert() { (exec 3<>"/dev/tcp/127.0.0.1/$1") 2>/dev/null; }

ports_libres() {
  local port
  for port in "$@"; do
    ouvert "$port" && erreur "le port $port est occupé : arrêter d'abord le processus qui l'emploie (Ctrl+C dans son terminal)"
  done
}

attendre() {   # port journal
  local i
  for i in $(seq 1 120); do
    if ouvert "$1"; then sleep 1; return; fi
    sleep 0.5
  done
  tail -20 "$2" >&2
  erreur "rien n'écoute sur le port $1 après 60 s (journal ci-dessus)"
}

lancer_hotel() {   # nom port journal [jar] [options...]
  local nom=$1 port=$2 journal=$3 jar=${4:-$SOURCE/hotel/target/hotel-1.0.0.jar}
  shift 3; [ $# -gt 0 ] && shift
  java -jar "$jar" "--spring.config.additional-location=file:config/hotels/$nom.yaml" \
       "--spring.datasource.url=jdbc:h2:file:$TEMP/donnees/$nom" "$@" >>"$journal" 2>&1 &
  DERNIER=$!; PIDS+=("$DERNIER")
  attendre "$port" "$journal"
}

lancer_agence() {   # nom port journal [jar]
  java -jar "${4:-$SOURCE/agence/target/agence-1.0.0.jar}" \
       "--spring.config.additional-location=file:config/agences/$1.yaml" >"$3" 2>&1 &
  PIDS+=("$!")
  attendre "$2" "$3"
}

sonde() {   # fichier, puis les arguments de sonde_grpc.py
  local fichier=$1; shift
  { "$PYTHON" "$OUTILS/sonde_grpc.py" "$@" 2>&1; echo; } | tee -a "$fichier"
}

chercher() {   # fichier configuration : une recherche dans le comparateur, puis quitter
  printf 'chercher\n2027-01-15\n2027-01-18\n2\n\n0\nquitter\n' \
    | java -Djdk.console=java.base -jar "$SOURCE/comparateur/target/comparateur-1.0.0.jar" "$2" 2>&1 \
    | grep -v '^WARNING' | tee "$1"
}

verifier_jars() {
  local j
  for j in hotel agence comparateur; do
    [ -f "$SOURCE/$j/target/$j-1.0.0.jar" ] || erreur "$j-1.0.0.jar absent : la commande mvn clean package le construit"
  done
}

verifier_python() {
  PYTHON="$VENV/bin/python"
  if ! "$PYTHON" -c 'import grpc, grpc_reflection' 2>/dev/null; then
    echo "Installation des bibliothèques Python dans $VENV..."
    python3 -m venv "$VENV" || erreur "création impossible ; sous Ubuntu : sudo apt install python3-venv"
    "$VENV/bin/pip" install -q grpcio grpcio-reflection protobuf || erreur "pip a échoué (Internet nécessaire)"
  fi
}

verifier_maven() {
  command -v "$MVN" >/dev/null || erreur "Maven introuvable dans le terminal (3.9 ou plus nécessaire)"
  command -v javac >/dev/null || erreur "javac introuvable : un JDK 17 ou plus est nécessaire, pas un simple JRE"
}

# ------------------------------------------------------------------ A0
a0() {
  local bonjour=${1:-} s=hai704i.bonjour.v1.Accueil c=localhost:50051
  [ -f "$bonjour/pom.xml" ] || erreur "usage : capturer.sh A0 /chemin/vers/bonjour-grpc (le dossier qui contient pom.xml)"
  verifier_maven; ports_libres 50051 50052
  echo "Construction de bonjour-grpc..."
  (cd "$bonjour" && "$MVN" -q -DskipTests package) || erreur "la construction de bonjour-grpc a échoué"
  (cd "$bonjour" && exec "$MVN" -q exec:java@serveur) >"$TEMP/bonjour.log" 2>&1 &
  PIDS+=("$!")
  attendre 50051 "$TEMP/bonjour.log"
  sonde "$DOSSIER/1-reflexion.txt" liste $c
  sonde "$DOSSIER/1-reflexion.txt" decrire $c $s
  sonde "$DOSSIER/2-unaire.txt" appel $c $s/Saluer '{"prenom":"Ada"}'
  sonde "$DOSSIER/3-flux-serveur.txt" appel $c $s/SaluerPlusieursFois '{"prenom":"Ada","nombre":5,"intervalle_ms":500}'
  sonde "$DOSSIER/4-INVALID_ARGUMENT.txt" appel $c $s/Saluer '{}'
  sonde "$DOSSIER/5-DEADLINE_EXCEEDED.txt" appel $c $s/SaluerPlusieursFois '{"prenom":"Ada","nombre":10,"intervalle_ms":2000}' --delai 5
  sonde "$DOSSIER/6-UNAVAILABLE.txt" appel localhost:50052 $s/Saluer '{"prenom":"Ada"}'
  sonde "$DOSSIER/7-erreur-transport-TLS.txt" appel $c $s/Saluer '{"prenom":"Ada"}' --tls
}

# ------------------------------------------------------------------ A3
a3() {
  verifier_jars; ports_libres 9101 9102 9103
  local peyrou=localhost:9101 journal="$DOSSIER/8-journal-peyrou.txt" pid i
  local soleil=(-H x-agence-id=soleil -H x-agence-secret=demo-soleil-peyrou)
  local horizon=(-H x-agence-id=horizon -H x-agence-secret=demo-horizon-peyrou)
  local offre='"offre_id":"O-102-20270115-20270118-2"'
  lancer_hotel peyrou 9101 "$journal"; pid=$DERNIER

  sonde "$DOSSIER/1-UNAUTHENTICATED.txt" appel $peyrou $HOTEL/RechercherOffres "{$SEJOUR}"
  sonde "$DOSSIER/1-UNAUTHENTICATED.txt" appel $peyrou $HOTEL/RechercherOffres "{$SEJOUR}" \
        -H x-agence-id=soleil -H x-agence-secret=secret-errone
  sonde "$DOSSIER/2-deux-prix.txt" appel $peyrou $HOTEL/RechercherOffres "{$SEJOUR}" "${soleil[@]}" --tronquer 0
  sonde "$DOSSIER/2-deux-prix.txt" appel $peyrou $HOTEL/RechercherOffres "{$SEJOUR}" "${horizon[@]}" --tronquer 0
  for i in 1 2; do
    sonde "$DOSSIER/3-reservation-et-rejeu.txt" appel $peyrou $HOTEL/Reserver \
          "{\"id_demande\":\"releve-1\",$offre,$CLIENT}" "${soleil[@]}" --tronquer 0
  done
  sonde "$DOSSIER/4-FAILED_PRECONDITION.txt" appel $peyrou $HOTEL/Reserver \
        "{\"id_demande\":\"releve-2\",$offre,$CLIENT}" "${soleil[@]}"

  lancer_hotel saintroch 9102 "$TEMP/saintroch.log"
  sonde "$DOSSIER/5-PERMISSION_DENIED.txt" appel localhost:9102 $HOTEL/Reserver \
        "{\"id_demande\":\"releve-3\",\"offre_id\":\"O-11-20270115-20270118-2\",$CLIENT}" \
        -H x-agence-id=horizon -H x-agence-secret=demo-horizon-saintroch

  arreter "$pid"
  echo "=== hôtel du Peyrou arrêté, puis relancé ===" | tee -a "$journal" "$DOSSIER/6-rejeu-apres-redemarrage.txt"
  lancer_hotel peyrou 9101 "$journal"
  sonde "$DOSSIER/6-rejeu-apres-redemarrage.txt" appel $peyrou $HOTEL/Reserver \
        "{\"id_demande\":\"releve-1\",$offre,$CLIENT}" "${soleil[@]}" --tronquer 0

  lancer_hotel arceaux 9103 "$DOSSIER/9-journal-arceaux.txt" "" --hotel.lenteur=2s
  local lent="{\"id_demande\":\"releve-lent\",\"offre_id\":\"O-1-20270115-20270118-2\",$CLIENT}"
  local arceaux=(-H x-agence-id=soleil -H x-agence-secret=demo-soleil-arceaux)
  sonde "$DOSSIER/7-deadline-puis-rejeu.txt" appel localhost:9103 $HOTEL/Reserver "$lent" "${arceaux[@]}" --delai 1
  sleep 3
  sonde "$DOSSIER/7-deadline-puis-rejeu.txt" appel localhost:9103 $HOTEL/Reserver "$lent" "${arceaux[@]}" --delai 5 --tronquer 0
}

# ------------------------------------------------------------------ A4
a4() {
  verifier_jars; ports_libres 9101 9102 9103 9104 9201 9202
  lancer_hotel peyrou 9101 "$TEMP/peyrou.log"
  lancer_hotel saintroch 9102 "$TEMP/saintroch.log"
  lancer_hotel arceaux 9103 "$TEMP/arceaux.log"
  lancer_agence soleil 9201 "$DOSSIER/2-journal-agence-soleil.txt"
  lancer_agence horizon 9202 "$DOSSIER/3-journal-agence-horizon.txt"
  chercher "$DOSSIER/1-recherche-comparateur.txt" config/comparateur.properties
}

# ------------------------------------------------------------------ A7
a7() {
  verifier_jars; verifier_maven; ports_libres 9101 9102 9201
  local proto=contrat-hotel/src/main/proto/hai704i/hotel/v1/hotel.proto copie
  grep -q 'petit_dejeuner_inclus = 7' "$proto" \
    || erreur "le champ 7 est absent de $proto : ces sources sont antérieures à l'étape A7"
  for copie in ancien casse; do
    mkdir "$TEMP/$copie"
    tar --exclude=target --exclude=donnees --exclude=photos-recues -cf - . | tar -xf - -C "$TEMP/$copie"
  done
  sed -i '/petit_dejeuner_inclus/d' "$TEMP/ancien/$proto"
  sed -i 's/prix_sejour_centimes = 6;/prix_sejour_centimes = 16;/' "$TEMP/casse/$proto"
  { echo "=== ancien contrat, puis nouveau contrat (changement compatible)"; diff "$TEMP/ancien/$proto" "$proto"
    echo; echo "=== nouveau contrat, puis copie renumérotée (changement cassant)"; diff "$proto" "$TEMP/casse/$proto"
  } | tee "$DOSSIER/1-contrats-compares.txt"
  echo "Construction de l'ancienne agence, puis de l'hôtel au contrat renuméroté..."
  (cd "$TEMP/ancien" && "$MVN" -q -DskipTests -pl agence -am package) || erreur "construction de l'ancienne agence"
  (cd "$TEMP/casse" && "$MVN" -q -DskipTests -pl hotel -am package) || erreur "construction de l'hôtel renuméroté"
  sed 's/^agences=.*/agences=soleil/' config/comparateur.properties >"$TEMP/soleil.properties"
  local ancienne="$TEMP/ancien/agence/target/agence-1.0.0.jar" casse="$TEMP/casse/hotel/target/hotel-1.0.0.jar"
  local soleil=(-H x-agence-id=soleil -H x-agence-secret=demo-soleil-peyrou)

  lancer_hotel peyrou 9101 "$TEMP/peyrou.log"
  lancer_hotel saintroch 9102 "$TEMP/saintroch.log"
  lancer_agence soleil 9201 "$DOSSIER/4-journal-ancienne-agence.txt" "$ancienne"
  sonde "$DOSSIER/2-nouvel-hotel-champ-7.txt" appel localhost:9101 $HOTEL/RechercherOffres "{$SEJOUR}" "${soleil[@]}" --tronquer 0
  chercher "$DOSSIER/3-ancienne-agence-nouvel-hotel.txt" "$TEMP/soleil.properties"
  arreter_tout

  lancer_hotel peyrou 9101 "$TEMP/peyrou-casse.log" "$casse"
  lancer_hotel saintroch 9102 "$TEMP/saintroch-casse.log" "$casse"
  lancer_agence soleil 9201 "$TEMP/agence-casse.log" "$ancienne"
  chercher "$DOSSIER/5-ancienne-agence-hotel-renumerote.txt" "$TEMP/soleil.properties"
}

# ------------------------------------------------------------------ A7, changement de type
a7_type() {
  verifier_jars; verifier_maven; ports_libres 9101 9102 9201
  local proto=contrat-hotel/src/main/proto/hai704i/hotel/v1/hotel.proto copie
  local conv=hotel/src/main/java/hai704i/hotel/grpc/Conversions.java
  for copie in ancien type; do
    mkdir "$TEMP/$copie"
    tar --exclude=target --exclude=donnees --exclude=photos-recues -cf - . | tar -xf - -C "$TEMP/$copie"
  done
  sed -i '/petit_dejeuner_inclus/d' "$TEMP/ancien/$proto"
  sed -i 's/int64 prix_sejour_centimes = 6;/string prix_sejour_centimes = 6;/' "$TEMP/type/$proto"
  sed -i 's/setPrixSejourCentimes(o.prixCentimes())/setPrixSejourCentimes(String.valueOf(o.prixCentimes()))/' "$TEMP/type/$conv"
  grep -q 'string prix_sejour_centimes = 6;' "$TEMP/type/$proto" || erreur "le champ prix_sejour_centimes n'a pas pu être modifié"
  grep -q 'String.valueOf(o.prixCentimes())' "$TEMP/type/$conv" || erreur "Conversions.java n'a pas pu être modifié"
  { echo "=== nouveau contrat, puis copie au type modifié (changement cassant)"; diff "$proto" "$TEMP/type/$proto"
  } | tee "$DOSSIER/6-contrat-type-modifie.txt"
  echo "Construction de l'ancienne agence, puis de l'hôtel au type modifié..."
  (cd "$TEMP/ancien" && "$MVN" -q -DskipTests -pl agence -am package) || erreur "construction de l'ancienne agence"
  # les tests de l'hôtel attendent un prix entier : ils ne sont pas compilés dans cette copie
  (cd "$TEMP/type" && "$MVN" -q -Dmaven.test.skip=true -pl hotel -am package) || erreur "construction de l'hôtel au type modifié"
  sed 's/^agences=.*/agences=soleil/' config/comparateur.properties >"$TEMP/soleil.properties"
  local jar="$TEMP/type/hotel/target/hotel-1.0.0.jar"
  lancer_hotel peyrou 9101 "$TEMP/peyrou.log" "$jar"
  lancer_hotel saintroch 9102 "$TEMP/saintroch.log" "$jar"
  lancer_agence soleil 9201 "$TEMP/agence.log" "$TEMP/ancien/agence/target/agence-1.0.0.jar"
  chercher "$DOSSIER/7-ancienne-agence-hotel-type-modifie.txt" "$TEMP/soleil.properties"
}

ETAPE=${1:-}
case "$ETAPE" in A0|A3|A4|A7|A7-type) ;; *) sed -n '2,12p' "${BASH_SOURCE[0]}"; exit 1 ;; esac
shift
[ "$ETAPE" = A0 ] && [ -d "${1:-}" ] && set -- "$(cd "$1" && pwd)"
DOSSIER="$RELEVES/${ETAPE%-type}"
command -v java >/dev/null || erreur "java introuvable dans le terminal"
cd "$SOURCE" 2>/dev/null || erreur "dossier introuvable : $SOURCE (releves/ doit être à côté de source/)"
mkdir -p "$DOSSIER"
# les relevés numérotés d'une capture précédente ; A7-type complète ceux de A7 sans les effacer
[ "$ETAPE" = A7-type ] || rm -f "${DOSSIER:?}"/[0-9]-*.txt
verifier_python
case "$ETAPE" in A0) a0 "$@" ;; A3) a3 ;; A4) a4 ;; A7) a7 ;; A7-type) a7_type ;; esac
arreter_tout
echo; echo "Relevés $ETAPE écrits dans $DOSSIER :"; ls "$DOSSIER"
