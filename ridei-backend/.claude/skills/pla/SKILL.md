---
name: pla
description: Escriu el pla tècnic del backend Spring Boot per a una feature de Ridei amb funcional i contracte aprovats (ridei-specs/features/<slug>/pla-backend.md).
argument-hint: <slug>
---

# /pla — Pla tècnic del backend

Feature: `$0`. Parla en català. Les specs són a
`C:/Users/Roger/Documents/SoftwareProjects/GITHUB/ridei-specs` (d'ara endavant `SPECS`).

1. Llegeix `SPECS/features/$0/funcional.md` i `SPECS/features/$0/contracte.md`. Si algun dels dos
   no és `Aprovat`, atura't i digues-ho. Si `repos:` no inclou `backend`, digues que no cal pla.
2. Llegeix `CLAUDE.md`, `docs/architecture.md`, `docs/application-layer.md`,
   `docs/domain-layer.md`, `docs/error-handling.md`, `docs/testing.md` i el doc del mòdul afectat.
   Mira el cas d'ús germà més semblant del mateix mòdul i copia'n el patró.
3. Copia `SPECS/plantilles/pla-tecnic.md` a `SPECS/features/$0/pla-backend.md` amb
   `repo: backend` i omple:
   - Fitxers per capa i mòdul: `domain/model`, `domain/port/out`, `domain/exception`,
     `application/port/in` (`*UseCase`), `application` (`*Service` + `*Command`, `@Transactional`
     si escriu), `@Bean` a `BeanConfig`, controlador i DTO, adaptadors de sortida.
   - Migració Flyway nova (`V<n>__….sql`) si canvia l'esquema; mai editar-ne una d'aplicada.
   - Excepcions noves i la seva entrada al `GlobalExceptionHandler`; textos a
     `messages*.properties` (per defecte, `es`, `ca`) si n'hi ha.
   - Anti-IDOR: d'on surt l'usuari i com es carrega l'agregat propi.
   - Crides entre serveis (només si el contracte les justifica; reenviant el token del pilot).
   - Quin test cobreix cada criteri `PREFIX-NN` que inclogui `backend` (JUnit unitari de domini o
     servei, `@WebMvcTest`, o IT amb Testcontainers si el mòdul ja en té).
   - Impacte en desplegament: variables d'entorn noves, `docs/deployment.md`.
4. Deixa `estat: Esborrany`, resumeix el pla i recorda que s'aprova amb `/aprova-pla $0`.
   **No l'aprovis tu.**
