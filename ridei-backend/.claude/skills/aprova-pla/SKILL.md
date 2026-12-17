---
name: aprova-pla
description: Marca com a Aprovat el pla tècnic del backend d'una feature. Només la persona el pot llançar.
argument-hint: <slug>
disable-model-invocation: true
---

# /aprova-pla — Porta humana

La persona ha escrit aquesta comanda: això és l'aprovació del fitxer
`C:/Users/Roger/Documents/SoftwareProjects/GITHUB/ridei-specs/features/$0/pla-backend.md`.

1. Comprova que existeix, que està `Esborrany`, que el funcional i el contracte de la mateixa
   carpeta segueixen `Aprovat` i que `basat_en:` coincideix amb les seves versions actuals.
2. Comprova que la taula de traçabilitat té una fila per a cada criteri del funcional que inclou
   `backend` a `Repos:`.
3. Si alguna cosa falla, digues quina i no aprovis. Si no, posa `estat: Aprovat` i actualitza la
   columna Backend de `features/INDEX.md` a "Pla aprovat".
4. Pas següent: `/implementa $0`.
