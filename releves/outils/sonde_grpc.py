#!/usr/bin/env python3
"""Sonde gRPC en ligne de commande, par réflexion serveur (l'équivalent de Postman ou de grpcurl).

Utilisée pour produire les relevés du TP 4 là où Postman n'était pas disponible.
Dépendances : pip install grpcio grpcio-reflection protobuf

  sonde_grpc.py liste   <cible>                         services annoncés par la réflexion
  sonde_grpc.py decrire <cible> <symbole>               un service, une méthode ou un message
  sonde_grpc.py appel   <cible> <Service/Methode> <json> [-H cle=valeur]... [--delai s] [--tls]

<cible> est « hôte:port » (pas une URL). Le JSON emploie les noms de champs du .proto.
"""
import argparse
import json
import sys
import time

import grpc
from google.protobuf import descriptor_pb2, descriptor_pool, json_format, message_factory
from grpc_reflection.v1alpha import reflection_pb2

# Les messages de réflexion v1 et v1alpha sont identiques ; seul le chemin du service change.
# Spring gRPC et ProtoReflectionServiceV1 servent la v1.
CHEMIN_V1 = "/grpc.reflection.v1.ServerReflection/ServerReflectionInfo"


class Reflexion:
    def __init__(self, canal):
        self._appel = canal.stream_stream(
            CHEMIN_V1,
            request_serializer=reflection_pb2.ServerReflectionRequest.SerializeToString,
            response_deserializer=reflection_pb2.ServerReflectionResponse.FromString)
        self.pool = descriptor_pool.DescriptorPool()
        self._fichiers = set()

    def _demander(self, requete):
        reponse = next(iter(self._appel(iter([requete]), timeout=5)))
        if reponse.HasField("error_response"):
            raise RuntimeError(f"réflexion : {reponse.error_response.error_message}")
        return reponse

    def services(self):
        r = self._demander(reflection_pb2.ServerReflectionRequest(list_services=""))
        return [s.name for s in r.list_services_response.service]

    def charger(self, symbole):
        r = self._demander(reflection_pb2.ServerReflectionRequest(file_containing_symbol=symbole))
        fichiers = [descriptor_pb2.FileDescriptorProto.FromString(o)
                    for o in r.file_descriptor_response.file_descriptor_proto]
        par_nom = {f.name: f for f in fichiers}
        for f in fichiers:
            self._ajouter(f, par_nom)

    def _ajouter(self, f, par_nom):
        if f.name in self._fichiers:
            return
        for dep in f.dependency:
            if dep not in self._fichiers:
                if dep not in par_nom:
                    r = self._demander(reflection_pb2.ServerReflectionRequest(file_by_filename=dep))
                    for o in r.file_descriptor_response.file_descriptor_proto:
                        d = descriptor_pb2.FileDescriptorProto.FromString(o)
                        par_nom[d.name] = d
                self._ajouter(par_nom[dep], par_nom)
        self.pool.Add(f)
        self._fichiers.add(f.name)


def canal_vers(cible, tls):
    if "://" in cible:
        sys.exit(f"cible « {cible} » : « hôte:port » attendu, pas une URL")
    return grpc.secure_channel(cible, grpc.ssl_channel_credentials()) if tls else grpc.insecure_channel(cible)


def tronquer(texte, n):
    return texte if n <= 0 or len(texte) <= n else texte[:n] + f"... ({len(texte)} caractères)"


def en_json(message, n):
    return tronquer(json.dumps(json_format.MessageToDict(message, preserving_proto_field_name=True),
                               ensure_ascii=False), n)


def statut_echec(e, debut):
    print(f"<- statut (+{time.monotonic() - debut:.3f} s) : {e.code().name}")
    if e.details():
        print(f"   description : {e.details()}")


def main():
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    p.add_argument("commande", choices=["liste", "decrire", "appel"])
    p.add_argument("cible")
    p.add_argument("reste", nargs="*")
    p.add_argument("-H", dest="entetes", action="append", default=[], help="métadonnée cle=valeur")
    p.add_argument("--delai", type=float, default=10.0, help="deadline en secondes")
    p.add_argument("--tls", action="store_true", help="TLS (sinon texte clair)")
    p.add_argument("--tronquer", type=int, default=400, help="longueur maximale affichée par message")
    a = p.parse_args()

    canal = canal_vers(a.cible, a.tls)
    refl = Reflexion(canal)
    try:
        if a.commande == "liste":
            for s in refl.services():
                print(s)
            return
        if a.commande == "decrire":
            symbole = a.reste[0]
            refl.charger(symbole.split("/")[0] if "/" in symbole else symbole)
            if "/" in symbole:
                service, methode = symbole.split("/")
                m = refl.pool.FindServiceByName(service).methods_by_name[methode]
                print(f"rpc {m.name}({'stream ' if m.client_streaming else ''}{m.input_type.full_name}) "
                      f"returns ({'stream ' if m.server_streaming else ''}{m.output_type.full_name})")
                return
            try:
                s = refl.pool.FindServiceByName(symbole)
                print(f"service {s.full_name} :")
                for m in s.methods:
                    print(f"  rpc {m.name}({'stream ' if m.client_streaming else ''}{m.input_type.full_name}) "
                          f"returns ({'stream ' if m.server_streaming else ''}{m.output_type.full_name})")
            except KeyError:
                d = refl.pool.FindMessageTypeByName(symbole)
                print(f"message {d.full_name} :")
                for f in d.fields:
                    print(f"  {f.name} = {f.number}")
            return
    except grpc.RpcError as e:
        statut_echec(e, time.monotonic())
        sys.exit(1)

    # ---- appel
    service, methode = a.reste[0].split("/")
    corps = a.reste[1] if len(a.reste) > 1 else "{}"
    try:
        refl.charger(service)
    except grpc.RpcError as e:
        print("échec de la réflexion (niveau transport ou serveur) :")
        statut_echec(e, time.monotonic())
        sys.exit(1)
    m = refl.pool.FindServiceByName(service).methods_by_name[methode]
    entree = message_factory.GetMessageClass(m.input_type)
    sortie = message_factory.GetMessageClass(m.output_type)
    requete = json_format.Parse(corps, entree())
    metadonnees = [tuple(h.split("=", 1)) for h in a.entetes]
    chemin = f"/{service}/{methode}"
    print(f"-> {chemin}  ({'flux serveur' if m.server_streaming else 'unaire'}, deadline {a.delai:g} s"
          f"{', TLS' if a.tls else ', texte clair'})")
    for k, v in metadonnees:
        print(f"   métadonnée {k}: {v}")
    print(f"   requête : {en_json(requete, a.tronquer)}")
    debut = time.monotonic()
    try:
        if m.server_streaming:
            appel = canal.unary_stream(chemin, entree.SerializeToString, sortie.FromString)
            flux = appel(requete, timeout=a.delai, metadata=metadonnees)
            for i, r in enumerate(flux, 1):
                print(f"<- message {i} (+{time.monotonic() - debut:.3f} s) : {en_json(r, a.tronquer)}")
            print(f"<- statut (+{time.monotonic() - debut:.3f} s) : OK")
        else:
            appel = canal.unary_unary(chemin, entree.SerializeToString, sortie.FromString)
            r, _ = appel.with_call(requete, timeout=a.delai, metadata=metadonnees)
            print(f"<- réponse (+{time.monotonic() - debut:.3f} s) : {en_json(r, a.tronquer)}")
            print("<- statut : OK")
    except grpc.RpcError as e:
        statut_echec(e, debut)
        sys.exit(1)


if __name__ == "__main__":
    main()
