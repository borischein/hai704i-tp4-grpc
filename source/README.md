# README — TP 4 : hôtels, agences et comparateur en gRPC

HAI704I — Architectures logicielles distribuées · Université de Montpellier, Faculté des Sciences ·
Master 1 Informatique, parcours ICO · 2026–2027 · Boris Chein

Trois niveaux, en processus séparés, qui ne partagent que des contrats `.proto` :

```
comparateur ==flux==> agence(s) --unaire--> hôtel(s)
 (CLI)          (serveur ET client)     (serveur, JPA/H2)
```

Le README dit **comment** construire, lancer et utiliser l'application ; le compte-rendu dit **pourquoi**.

## 1. Prérequis et environnement

| Élément | Version nécessaire | Version employée |
| --- | --- | --- |
| JDK | 17 ou plus (le code est compilé pour Java 17) | OpenJDK 25.0.5.1, sous Ubuntu |
| Maven | 3.9 ou plus | celui d'Eclipse (m2e) ; 3.9.9 dans le terminal |
| Réseau | à la première construction | dépendances, `protoc` et `protoc-gen-grpc-java` viennent de Maven Central |

**Environnement de développement : Eclipse IDE**, avec son greffon Maven intégré, m2e.
Un terminal sert à lancer les processus et à capturer les relevés. Aucun élément ne dépend d'Eclipse : toutes les
commandes Maven fonctionnent aussi en ligne de commande.

Deux précautions :

- **Maven d'Ubuntu** (`/usr/share/maven`) : il a échoué ici avec « Unable to provision » sur le greffon Protobuf.
  Le Maven d'Eclipse et la distribution officielle 3.9.9 fonctionnent.
- **Windows** : construire dans un dossier au chemin court (`C:\dev\tp4`). Au-delà d'environ 260 caractères,
  `protoc` ne parvient plus à lancer son greffon (« The system cannot find the path specified »).

## 2. Les projets

Un projet Maven parent (`pom.xml`, parent Spring Boot 4.1.3 qui fixe toutes les versions) et cinq modules :

| Module | Rôle | Dépend de | Produit |
| --- | --- | --- | --- |
| `contrat-hotel` | `src/main/proto/hai704i/hotel/v1/hotel.proto` + code engendré | grpc-protobuf, grpc-stub | bibliothèque |
| `contrat-agence` | `src/main/proto/hai704i/agence/v1/agence.proto` + code engendré | grpc-protobuf, grpc-stub | bibliothèque |
| `hotel` | serveur gRPC d'un hôtel (Spring Boot, démarreur gRPC officiel, JPA/H2) | `contrat-hotel` | `hotel/target/hotel-1.0.0.jar` |
| `agence` | serveur gRPC pour le comparateur, client gRPC des hôtels (Spring Boot) | `contrat-hotel`, `contrat-agence` | `agence/target/agence-1.0.0.jar` |
| `comparateur` | client gRPC des agences et CLI (gRPC Java seul, sans Spring) | `contrat-agence` | `comparateur/target/comparateur-1.0.0.jar` |

Aucun module de processus ne dépend d'un autre : ils ne partagent que les contrats.

**Code engendré.** À chaque construction, `io.github.ascopes:protobuf-maven-plugin` lance `protoc` et
`protoc-gen-grpc-java` sur les `.proto` ; les classes (messages, `HotelGrpc`, `AgenceGrpc` : `…ImplBase` et stubs)
sont écrites dans `contrat-*/target/generated-sources/protobuf/`. Elles ne sont jamais modifiées à la main ni
versionnées : pour les changer, on change le `.proto`.

**Versions** (gérées par le parent Spring Boot 4.1.3) : grpc-java 1.84.1, Protocol Buffers 4.36.2,
protobuf-maven-plugin 5.1.12, Hibernate/Spring Data JPA et H2 de Spring Boot 4.1.3, JUnit 6.

**Organisation des sources.**

```
source/
|-- pom.xml                          parent : cinq modules
|-- contrat-hotel/, contrat-agence/  les .proto (aucun Java écrit à la main)
|-- hotel/src/main/java/hai704i/hotel/
|   |-- grpc/           ServiceHotelGrpc, Conversions, IdentiteAgence, JournalAppels
|   |-- service/        ServiceHotel (règles, sans gRPC), RefusHotel, ReservationDepot
|   |-- domaine/        Chambre, Sejour, Offre, AgencePartenaire, Reservation...
|   |-- depot/jpa/      ReservationEntite, ReservationJpa, ReservationDepotJpa
|   `-- configuration/  ProprietesHotel, ConfigurationHotel
|-- agence/src/main/java/hai704i/agence/
|   |-- grpc/           ServiceAgenceGrpc (serveur), Conversions, JournalAppels
|   |-- hotels/         ClientHotelGrpc (client), AnnuaireHotels (un canal par hôtel)
|   |-- service/        ServiceAgence (recherche parallèle, routage), PortHotel
|   |-- domaine/        Offres, ErreurHotel, RefusAgence, IdentifiantOffre
|   `-- configuration/  ProprietesAgence, ConfigurationAgence
|-- comparateur/src/main/java/hai704i/comparateur/
|   |-- console/        Console : la CLI, sans aucune classe gRPC
|   |-- client/         ClientAgences : tout l'accès gRPC (stubs, deadlines, statuts)
|   `-- modele/         Vues : ce que la console affiche
`-- config/             un fichier par hôtel, par agence, et pour le comparateur
```

## 3. Construire

**Dans Eclipse**

1. **File → Import… → Maven → Existing Maven Projects**, dossier `source/`, les six `pom.xml` cochés. Si le workspace
   contient déjà un projet `agence` ou `hotel` : **Advanced → Name template → `[groupId].[artifactId]`**.
2. Clic droit sur `tp4-grpc` → **Run As → Maven build…**, **Goals** : `clean package`, puis **Run**. La console doit
   finir par `BUILD SUCCESS`.
3. Clic droit sur `tp4-grpc` → **Maven → Update Project…**, tous les modules cochés : Eclipse voit alors les classes
   engendrées de `target/generated-sources/protobuf/`. Avant cela, des erreurs sur `HotelGrpc` ou `AgenceGrpc` sont normales.

**En ligne de commande**, depuis le dossier `source/` :

```
mvn clean package
```

Dans les deux cas, Maven engendre le code des deux contrats, compile les cinq modules, exécute les tests et produit les trois JAR
exécutables. `mvn clean package -DskipTests` construit sans les tests.

## 4. Lancer : ordre, ports, configuration

Chaque processus dans son propre terminal, **depuis le dossier `source/`** (les chemins `config/` et la base
`donnees/` sont relatifs à ce dossier). Ordre : les hôtels, puis les agences, puis le comparateur.

```
# 1. Hôtels (un terminal chacun)
java -jar hotel/target/hotel-1.0.0.jar \
     --spring.config.additional-location=file:config/hotels/peyrou.yaml
java -jar hotel/target/hotel-1.0.0.jar \
     --spring.config.additional-location=file:config/hotels/saintroch.yaml
java -jar hotel/target/hotel-1.0.0.jar \
     --spring.config.additional-location=file:config/hotels/arceaux.yaml

# 2. Agences (un terminal chacune)
java -jar agence/target/agence-1.0.0.jar \
     --spring.config.additional-location=file:config/agences/soleil.yaml
java -jar agence/target/agence-1.0.0.jar \
     --spring.config.additional-location=file:config/agences/horizon.yaml

# 3. Comparateur
java -jar comparateur/target/comparateur-1.0.0.jar config/comparateur.properties
```

Chaque hôtel et chaque agence affiche une ligne contenant « prêt » ou « prête » quand il est démarré.

**Depuis Eclipse**, il faut une configuration **Run Configurations… → Java Application** par processus :

| Processus | Project / Main class | Program arguments |
| --- | --- | --- |
| Hôtel | `hotel` / `hai704i.hotel.Application` | `--spring.config.additional-location=file:config/hotels/peyrou.yaml` |
| Agence | `agence` / `hai704i.agence.Application` | `--spring.config.additional-location=file:config/agences/soleil.yaml` |
| Comparateur | `comparateur` / `hai704i.comparateur.Application` | `config/comparateur.properties` |

Dans l'onglet **Arguments**, **Working directory** doit désigner le dossier `source/`.

| Processus | Fichier | Port | Rôle dans la démonstration |
| --- | --- | --- | --- |
| Hôtel du Peyrou | `config/hotels/peyrou.yaml` | 9101 | normal |
| Hôtel Saint-Roch | `config/hotels/saintroch.yaml` | 9102 | normal ; Horizon n'y a pas le droit de réserver |
| Hôtel des Arceaux | `config/hotels/arceaux.yaml` | 9103 | **lent** : 4 s, au-delà de la deadline des agences (2 s) |
| Hôtel Antigone | `config/hotels/antigone.yaml` | 9104 | **arrêté** : configuré chez les agences, non lancé |
| Voyages Soleil | `config/agences/soleil.yaml` | 9201 | agence |
| Horizon Voyages | `config/agences/horizon.yaml` | 9202 | agence, autres tarifs |
| Agence intruse | `config/agences/intruse.yaml` | 9203 | facultative : se présente avec de faux secrets |
| Comparateur | `config/comparateur.properties` | — | client des agences 9201 et 9202 |

Toute valeur se surcharge au lancement, sans recompiler :

- un hôtel lent **dans** la deadline (étape A5) : `... arceaux.yaml --hotel.lenteur=1s` ;
- un autre port : `--spring.grpc.server.port=9105` ;
- un hôtel de plus pour une agence : une entrée sous `agence.hotels` dans son fichier.

Pour ajouter l'agence au secret erroné : lancer `config/agences/intruse.yaml` comme les autres agences, puis le comparateur
avec `config/comparateur-intruse.properties`.

**Où se configure quoi.**

- Hôtel (`config/hotels/*.yaml`) : port, base, `hotel.code` (préfixe des références), nom, catégorie, adresse,
  `lenteur`, `chambres` (numéro, type, lits, `prix-base-centimes`, photo, `petit-dejeuner-inclus` ajouté à l'étape A7),
  `agences` partenaires (`id`, `secret`, `tarif-pourcent`, `peut-reserver`).
- Agence (`config/agences/*.yaml`) : port, `identifiant` présenté aux hôtels, `delai-hotel` (deadline de chaque
  appel), `hotels` interrogés (`cle`, `nom`, `cible` « hôte:port », `secret` que cet hôtel lui a attribué).
- Comparateur (`config/comparateur.properties`) : agences (`nom`, `cible`), `delai.recherche.ms`, `delai.appel.ms`,
  `dossier.photos`.

Les secrets sont des valeurs de démonstration ; aucun vrai secret, aucune donnée de paiement.

**Arrêt propre.** Serveurs : `Ctrl+C` (Spring arrête le serveur gRPC et ferme les canaux de l'agence vers les
hôtels : « canal vers l'hôtel … fermé »). Comparateur : commande `quitter` (« Canaux fermés. Au revoir. »).

## 5. Utiliser la CLI du comparateur

| Commande | Effet |
| --- | --- |
| `chercher` | demande l'arrivée et le départ (AAAA-MM-JJ), le nombre de personnes, le prix maximal en euros (vide : aucun) et un nombre d'offres d'arrêt (0 : toutes) ; affiche les offres au fil de l'eau, puis le classement par prix |
| `voir N` | détail de l'offre de rang N du dernier classement |
| `photo N` | enregistre la photo de la chambre dans `photos-recues/`, puis l'ouvre si l'environnement est graphique |
| `reserver N` | demande prénom et nom, affiche la référence, puis propose de renvoyer la même demande (rejeu) |
| `rejouer` | renvoie la dernière demande de réservation à l'identique (même clé `id_demande`) |
| `aide`, `quitter` | liste des commandes ; arrêt propre |

Les montants saisis acceptent la virgule ou le point (`350` ou `350,50`). Un prix
maximal de `0` est un vrai plafond : il ne rend aucune offre. Un refus s'affiche
`refus : <NATURE> -- <description>`, une panne `panne : <NATURE> -- <description>`.

## 6. Base de données

Une base H2 **en fichier** par hôtel : `jdbc:h2:file:./donnees/<hôtel>` (par exemple `source/donnees/peyrou.mv.db`).
Les réservations et leurs clés de rejeu survivent au redémarrage. Repartir d'une base vide : arrêter l'hôtel,
supprimer `donnees/<hôtel>.mv.db` (ou tout le dossier `donnees/`).

## 7. Jeu de données de la démonstration

| Hôtel | Chambres (lits, prix de base par nuit) | Tarifs |
| --- | --- | --- |
| Hôtel du Peyrou 4* | 101 Simple (1, 70 €), 102 Double (2, 110 €), 201 Twin (2, 105 €), 301 Suite (4, 220 €) | Soleil 90 %, Horizon 105 % |
| Hôtel Saint-Roch 3* | 11 Double (2, 90 €), 12 Familiale (4, 150 €), 21 Simple (1, 60 €) | Soleil 92 %, Horizon 100 % (sans réservation) |
| Hôtel des Arceaux 2* | 1 Double (2, 65 €), 2 Twin (2, 68 €) | Soleil 95 %, Horizon 100 % |
| Hôtel Antigone 3* | A1 Double (2, 95 €) | Soleil 90 %, Horizon 100 % |

Séjour de démonstration : du 2027-01-15 au 2027-01-18 (3 nuits), 2 personnes. Le petit déjeuner
est inclus pour les chambres 102 et 301 du Peyrou et 12 de Saint-Roch. Les photos d'exemple sont dans
`hotel/src/main/resources/photos/`.

## 8. Appeler un service dans Postman

1. *New* → *gRPC* (pas une requête HTTP) ; adresse `localhost:9101` (hôtel) ou `localhost:9201` (agence),
   sans `http://` ; cadenas TLS **désactivé**.
2. *Use server reflection* : Postman liste `hai704i.hotel.v1.Hotel` (ou `hai704i.agence.v1.Agence`). Sans réflexion :
   *Import a .proto file* (`contrat-*/src/main/proto/...`).
3. Pour un hôtel, onglet *Metadata* : `x-agence-id` = `soleil`, `x-agence-secret` = `demo-soleil-peyrou`.
4. Message JSON, par exemple pour `RechercherOffres` :

```json
{"sejour": {"arrivee": {"year": 2027, "month": 1, "day": 15},
            "depart":  {"year": 2027, "month": 1, "day": 18}, "personnes": 2},
 "prix_max_centimes": "40000"}
```

Un `int64` s'écrit entre guillemets et un `bytes` (la photo) apparaît en base64 : c'est la représentation JSON
de Protobuf dans l'outil ; sur le fil, le message est binaire.

En ligne de commande, `releves/outils/sonde_grpc.py` fait la même chose par réflexion
(`pip install grpcio grpcio-reflection protobuf`) :

```
python3 sonde_grpc.py liste localhost:9101
python3 sonde_grpc.py appel localhost:9101 \
        hai704i.hotel.v1.Hotel/RechercherOffres '{...}' \
        -H x-agence-id=soleil -H x-agence-secret=demo-soleil-peyrou
```

## 9. Refaire les relevés

`releves/outils/capturer.sh` lance les processus, fait les appels et enregistre les sorties dans `releves/`. Il emploie des
bases temporaires. L'application doit être construite, et ses processus arrêtés (mêmes ports). Python 3 est nécessaire ;
A0 et A7 demandent aussi Maven dans le terminal (variable `MVN` pour en désigner un autre).

```
bash releves/outils/capturer.sh A0 /chemin/vers/bonjour-grpc
bash releves/outils/capturer.sh A3
bash releves/outils/capturer.sh A4
bash releves/outils/capturer.sh A7
bash releves/outils/capturer.sh A7-type
```

## 10. Tests

La construction (`clean package`) exécute :

| Module | Classe | Ce qu'elle vérifie |
| --- | --- | --- |
| hotel | `ServiceHotelTest` | règles sans réseau ni base : tarif par agence, liste vide, prix maximal absent ≠ 0, chevauchement, rejeu, refus distingués |
| hotel | `ServiceHotelGrpcTest` | le service gRPC par un vrai stub sur un canal en mémoire : métadonnées, statuts, photo, rejeu |
| hotel | `ReservationDepotJpaTest` | JPA/H2 : écriture, clé de rejeu, requête de chevauchement |
| agence | `ServiceAgenceGrpcTest` | l'agence et de faux hôtels en mémoire : flux, ordre d'arrivée, échec nommé, clé de rejeu transmise |
| comparateur | `ClientAgencesTest` | la couche client face à une fausse agence : flux, agence absente, annulation, traduction des statuts |

## 11. Parties bonus

Aucune partie bonus (B à E) n'est réalisée.
