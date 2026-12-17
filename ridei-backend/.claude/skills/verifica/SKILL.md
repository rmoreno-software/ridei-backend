---
name: verifica
description: Verifica amb un agent independent que la implementació del backend compleix el funcional i el contracte d'una feature de Ridei, i n'escriu la matriu de traçabilitat.
argument-hint: <slug>
context: fork
agent: verificador
background: false
---

Verifica la feature `$ARGUMENTS` al backend Spring Boot (repo `backend`).

- Specs: `C:/Users/Roger/Documents/SoftwareProjects/GITHUB/ridei-specs/features/$ARGUMENTS/`
  (`funcional.md`, `contracte.md`, `pla-backend.md`).
- Plantilla del resultat: `C:/Users/Roger/Documents/SoftwareProjects/GITHUB/ridei-specs/plantilles/verificacio.md`.
- Escriu el resultat a `…/features/$ARGUMENTS/verificacio-backend.md`.
- Ordres de comprovació: `./mvnw clean verify -pl <mòduls tocats> -am` (els IT necessiten Docker;
  si no està en marxa, digues-ho i passa només `test`).
- Canvis a revisar: diff contra la branca base (`main`, o `develop` si la branca surt d'allà) i
  els canvis sense commit.
