# Sprint 4 — AffiliateLink en production

## Le brief dans le code

| Point du PDF | Dans AffiliateLink |
| --- | --- |
| Configuration | AffiliateRules charge les trois parametres metier ci-dessous. |
| Profils | dev utilise MySQL et Grafana en local. test coupe les exports et laisse les tests fournir la base. prod charge la configuration et les secrets depuis l'environnement. |
| Logs | Les evenements metier contiennent un resultat, une raison ou un modele. Les champs de correlation suivent la trace de la requete. |
| Actuator | Sur le port 8081, /actuator/health et ses sondes liveness et readiness exposent un statut. /actuator/info et /actuator/metrics exigent un JWT administrateur. Info affiche le nom, la description, la version, le contact et le developpeur. |
| Metriques | Micrometer enregistre les six mesures du tableau ci-dessous. Les mesures techniques sont fournies par Spring Boot. |
| Observabilite | Le vrai POST /api/v1/postbacks ouvre une observation. Dans Grafana, Prometheus affiche les mesures, Tempo affiche la trace et Loki contient les logs metier envoyes en OTLP par l'appender Logback OpenTelemetry. |

| Variable | Valeur par defaut |
| --- | --- |
| APP_AFFILIATE_ATTRIBUTION_WINDOW | 30d |
| APP_AFFILIATE_BILLABLE_CLICK_INTERVAL | 10m |
| APP_AFFILIATE_POSTBACK_REQUESTS_PER_MINUTE | 60 |

| Mesure | Type | Tags |
| --- | --- | --- |
| affiliate.clics | Counter | facturable = true ou false |
| affiliate.postbacks | Timer | resultat = accepte, doublon ou refuse. raison = CLIC_INCONNU, AUTRE_MARQUE, FENETRE_DEPASSEE, TYPE_INCOMPATIBLE, BUDGET_EPUISE ou AUCUNE |
| affiliate.postbacks.limites | Counter | Aucun |
| affiliate.commissions | Counter | modele = CPC, CPL ou CPA |
| affiliate.commissions.decisions | Counter | decision = validee ou refusee |
| affiliate.campagnes.pauses | Counter | cause = budget_epuise ou advertiser_suspendu |

Le timer mesure le traitement metier et la transaction. Les requetes bloquees
par le limiteur alimentent le compteur dedie. Les compteurs de clics, commissions
et pauses s'incrementent une fois les ecritures confirmees.

## Essayer en local

Depuis la racine Maven, renseigner le fichier local `.env`, a cote du `pom.xml`.
Docker Compose et le profil Spring `dev` lisent ce fichier. Il regroupe les
identifiants MySQL et Grafana, les chemins des cles JWT, le secret de suivi des clics,
les regles metier et les adresses OTLP. Il est ignore par Git.

```sh
docker compose -f compose.dev.yaml up -d mysql lgtm
mvn spring-boot:run
```

Dans IntelliJ, utiliser la configuration `AffiliateLink Local`. Pour provisionner
un administrateur local, remplir `APP_SECURITY_ADMIN_EMAIL` et
`APP_SECURITY_ADMIN_PASSWORD` dans `.env`. Les deux champs peuvent rester vides.

Le profil dev est actif par defaut. Ouvrir Grafana sur http://localhost:3000,
se connecter comme admin avec GRAFANA_ADMIN_PASSWORD et ouvrir le dashboard
AffiliateLink. Le collecteur OTLP ecoute sur localhost:4318.

### Montrer le parcours du brief

1. Coté AffiliateLink, activer une campagne CPA et ouvrir le lien d'affiliation
   du publisher. Recuperer la valeur de aff_click_id dans l'URL de redirection.
2. Avec le JWT de la marque, demander un token sur POST /api/advertisers/me/postback-tokens.
   Envoyer le payload ci-dessous a POST /api/v1/postbacks avec ce token Bearer.
   Attendre 201. Rejouer la meme requete pour un 200 sans seconde commission.
   Refaire avec un UUID inconnu pour un 404.
3. Dans Grafana, observer les trois resultats dans le panneau Postbacks. Dans
   Explore, choisir Tempo, chercher AffiliateLink, ouvrir le span
   affiliate.conversion.declare et suivre le lien vers ses logs dans Loki.

    {"clickId":"UUID_DU_CLIC","orderNumber":"SPRINT4-001","type":"SALE","saleAmount":50.00}

## Lancer le meme JAR en production

Activer SPRING_PROFILES_ACTIVE=prod et fournir DB_URL, DB_USERNAME, DB_PASSWORD,
APP_AFFILIATE_IP_HASH_SECRET, JWT_PRIVATE_KEY_PEM et JWT_PUBLIC_KEY_PEM.
Utiliser le PEM multiligne PKCS#8 pour la cle privee et X.509 pour la cle publique.
Activer APP_TRACING_EXPORT_ENABLED=true et indiquer le collecteur avec OTEL_EXPORTER_OTLP_ENDPOINT ou les endpoints propres
aux signaux. Activer l'export de metriques avec APP_OTLP_METRICS_ENABLED=true.
APP_TRACE_SAMPLING_PROBABILITY permet de regler l'echantillonnage des traces
(0.1 par defaut). APP_CONTACT et APP_DEVELOPER personnalisent /actuator/info.
