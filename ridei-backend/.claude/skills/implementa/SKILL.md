---
name: implementa
description: Implementa al backend Spring Boot una feature de Ridei seguint el seu pla aprovat, amb tests primer a partir dels criteris d'acceptació.
argument-hint: <slug>
---

# /implementa — Desenvolupament al backend

Feature: `$0`. Specs a `C:/Users/Roger/Documents/SoftwareProjects/GITHUB/ridei-specs`
(`SPECS`). Parla en català. Fes servir `.\mvnw.cmd` a PowerShell o `./mvnw` a Bash.

## Abans de començar

1. `SPECS/features/$0/pla-backend.md` ha de ser `Aprovat`, i el funcional i el contracte també. Si
   no, atura't.
2. Comprova la branca: si ets a `main` o `develop`, crea `feature/$0` abans de tocar res.
3. Actualitza la columna Backend de `SPECS/features/INDEX.md` a "En desenvolupament" i posa el
   funcional en `estat: En desenvolupament` si encara no ho està.

## Com treballar

Segueix l'ordre del pla. Per a cada pas:

1. **Tests primer.** Escriu els tests dels criteris del pas. Cada test cita el criteri:
   `@DisplayName("PREFIX-01 — rebutja un valor buit")`. Comprova que fallen pel motiu esperat
   (`./mvnw test -pl <modul> -Dtest=<Classe>`).
2. Escriu el codi mínim perquè passin seguint `CLAUDE.md` i `docs/`: domini pur, servei amb
   `@Transactional` si escriu, `@Bean` a `BeanConfig`, excepció mapejada al
   `GlobalExceptionHandler`, migració Flyway nova.
3. Torna a passar els tests del mòdul.

## Regles

- **El funcional i el contracte manen.** Si el codi demana una cosa que no hi és o que els
  contradiu, **atura't i pregunta**. Si és un canvi funcional o de contracte, s'ha de tornar a
  `ridei-specs` i reaprovar.
- Si el pla s'equivoca en un detall tècnic sense efecte funcional, adapta'l i apunta el canvi a la
  secció "Riscos i decisions" del pla.
- No extreguis codi compartit entre mòduls (la duplicació és intencionada).

## En acabar

1. `./mvnw clean verify` dels mòduls tocats (cal Docker per als IT de circuits).
2. Actualitza `docs/api-reference.md`, el doc del mòdul i `CLAUDE.md` si canvien.
3. Resumeix i proposa `/verifica $0`. No facis commit si la persona no ho demana.
