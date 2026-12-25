# AffiliateLink

API Spring Boot 4.1.2 pour gérer des campagnes d’affiliation, rediriger les clics et traiter les postbacks authentifiés des marques.

## Déploiement

### Architecture

Nginx termine TLS sur le VPS et transmet les requêtes aux ports locaux réservés à AffiliateLink. Seul `/actuator/health` est routé vers le port de gestion. Nginx remplace les en-têtes de proxy avec ceux de la connexion réelle pour que l’application puisse identifier l’IP du visiteur. Le conteneur Spring Boot utilise `db:5432` sur le réseau Compose privé. PostgreSQL conserve ses données dans le volume `postgres_data`.

Docker rootless et l’unité systemd s’exécutent sous le compte de déploiement Linux. Le répertoire, le daemon Docker et le volume PostgreSQL sont propres à ce compte. Le conteneur Java utilise l’UID 10001. Avec le mécanisme *linger*, l’unité démarre au boot sans session SSH. Si un conteneur s’arrête, Compose rend la main à systemd, qui redémarre la pile. Les mises à jour peuvent occasionner une courte interruption.

### Lancement local avec PostgreSQL

Créer `.env` à partir de [.env.example](.env.example). Si un `.env` de développement existe déjà, utiliser un fichier distinct comme `.env.compose` et ajouter `--env-file .env.compose` aux commandes Compose. Une fois le fichier renseigné, exécuter depuis la racine Maven.

~~~sh
chmod 600 .env
docker compose up --build --wait --wait-timeout 180
docker compose ps
curl -fsS http://127.0.0.1:8081/actuator/health
docker compose down
~~~

Le statut attendu est `{"status":"UP"}`. Un `docker compose up` ultérieur réutilise le volume. En local, utiliser `http://localhost:8080` comme base des liens. Le [mode de développement MySQL et Grafana](monitoring/README.md) utilise `compose.dev.yaml`. Les migrations MySQL existantes sont conservées et le profil de production exécute les migrations PostgreSQL. Pour reprendre des données MySQL existantes, prévoir une migration de données avant la bascule.

### Variables d’environnement

| Variable | Utilisation |
| --- | --- |
| `DB_USERNAME`, `DB_PASSWORD` | Identifiants PostgreSQL. Compose fixe `DB_URL` à `jdbc:postgresql://db:5432/affiliatelink`. |
| `APP_AFFILIATE_IP_HASH_SECRET` | Secret d’au moins 32 octets pour hacher les adresses IP. |
| `APP_AFFILIATE_TRACKING_BASE_URL` | Origine publique `https://<domaine>` des liens générés, sans slash final. |
| `JWT_PRIVATE_KEY_PEM`, `JWT_PUBLIC_KEY_PEM` | Paire RSA au format PEM. Clé privée PKCS#8 et clé publique X.509. Dans le fichier Compose, entourer chaque bloc PEM multiligne de guillemets simples. Conserver la même paire entre versions pour que les JWT en cours restent valides. |
| `APP_SECURITY_ADMIN_EMAIL`, `APP_SECURITY_ADMIN_PASSWORD` | Identifiants pour créer le premier administrateur. Les deux variables sont facultatives. |
| `APP_HTTP_PORT`, `APP_MANAGEMENT_PORT` | Ports d’écoute locaux sur le VPS. Les ports par défaut en développement sont 8080 et 8081. Aligner le site Nginx sur les ports réservés. |
| `APP_IMAGE` | Image Compose. Par défaut, `affiliatelink:local`. En production, le script écrit la référence GHCR par digest dans `release.env`. |

Les secrets applicatifs restent dans `~/affiliatelink/.env`, détenu par le compte de déploiement avec le mode `600`. Créer le fichier côté serveur avant le premier déploiement. Pour générer une paire PEM, utiliser `openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:3072 -out private.pem`, puis `openssl pkey -in private.pem -pubout -out public.pem`, dans un répertoire privé hors dépôt. Le secret de hachage peut être généré avec `openssl rand -hex 32`.

### Première installation sur un VPS partagé

1. Réserver auprès de l’administrateur un compte Linux dédié sans sudo, un sous-domaine et deux ports TCP libres sur `127.0.0.1`. Le modèle Nginx utilise 18080 et 18081. Reporter les ports attribués dans `APP_HTTP_PORT`, `APP_MANAGEMENT_PORT` et le site Nginx. Créer un enregistrement A pour le sous-domaine vers l’IP publique du VPS, puis vérifier avec `dig +short` ou `nslookup`.
2. Installer la clé **publique** de Jenkins dans `~/.ssh/authorized_keys` (mode `600`, répertoire `.ssh` en `700`) et tester la connexion par clé. Si le compte accepte les mots de passe SSH, transmettre le [modèle de configuration par compte](deploy/00-affiliatelink-ssh.conf) à l’administrateur pour qu’il l’adapte et valide la configuration avec `sshd -t`. L’administrateur vérifie la politique d’accès root et les règles UFW du VPS. Les accès réseau nécessaires sont le port SSH défini sur le serveur et les ports 80 et 443. PostgreSQL et les deux ports locaux restent fermés à Internet.
3. Utiliser Docker Engine 28 ou supérieur avec Compose en mode rootless sous le compte dédié. Demander à l’administrateur les prérequis, dont `uidmap` et `dbus-user-session`. Sur un VPS où le daemon Docker système est déjà utilisé, installer celui du compte dédié avec `dockerd-rootless-setuptool.sh install --force`. L’administrateur active le démarrage sans connexion SSH avec `sudo loginctl enable-linger <compte>`. Le script de déploiement utilise aussi Bash, curl, jq et flock. [Instructions Docker rootless](https://docs.docker.com/engine/security/rootless/).
4. Depuis une session SSH du compte dédié, installer les fichiers depuis une copie du dépôt et renseigner `~/affiliatelink/.env` avec le mode `600`.

   ~~~sh
   install -d -m 700 "$HOME/affiliatelink" "$HOME/affiliatelink/bin" "$HOME/.config/systemd/user"
   install -m 700 deploy/release.sh "$HOME/affiliatelink/bin/release"
   install -m 644 deploy/affiliatelink.service "$HOME/.config/systemd/user/affiliatelink.service"
   systemctl --user daemon-reload
   systemctl --user enable affiliatelink.service
   ~~~

   Le premier déploiement créera le lien `current` et démarrera le service. Si le package est privé, donner au compte VPS accès en lecture et authentifier Docker sous ce compte avec `docker login ghcr.io -u <compte-github>` et un token classique limité à `read:packages`. Protéger `~/.docker` en mode `700` et `config.json` en mode `600` si présent. [Permissions et authentification GHCR](https://docs.github.com/en/packages/working-with-a-github-packages-registry/working-with-the-container-registry#authenticating-to-the-container-registry).

5. Transmettre [le site Nginx](deploy/nginx.conf) à l’administrateur pour qu’il l’ajoute aux sites existants. Remplacer `affiliate.example.com` et les ports d’exemple par les valeurs réservées. L’administrateur vérifie avec `sudo nginx -t`, recharge Nginx et configure HTTPS pour ce seul sous-domaine avec `sudo certbot --nginx --redirect -d <sous-domaine>`. [Instructions Certbot pour Nginx](https://certbot.eff.org/instructions?ws=nginx&os=snap).

### Jenkins et déploiement continu

Configurer un projet **Multibranch Pipeline** à partir du dépôt GitHub avec le [plugin GitHub Branch Source](https://plugins.jenkins.io/github-branch-source/). Ajouter un webhook de push pointant sur `https://<jenkins>/github-webhook/` et limiter la découverte aux branches internes de confiance. Les branches pouvant modifier le Jenkinsfile et utiliser le registre doivent être réservées aux personnes autorisées à publier. Installer Credentials Binding, JUnit et [Coverage](https://plugins.jenkins.io/coverage). L’agent `linux-docker` doit disposer de Java 17+, Maven 3.9+, Docker pour Testcontainers, BuildKit, Bash, Git, OpenSSH, curl et jq.

| Paramètre Jenkins | Configuration |
| --- | --- |
| `GHCR_IMAGE` | Dépôt de l’image, par exemple `ghcr.io/bilalzarrik01/affiliatelink`. |
| `DEPLOY_HOST`, `DEPLOY_PORT`, `PRODUCTION_URL` | Hôte SSH du VPS, port SSH (22 par défaut) et origine HTTPS publique, sans slash final. |
| `ghcr-push` | Credential *Username with password* avec le compte GitHub et un token classique autorisé à publier sur ce package (`write:packages`). |
| `vps-deploy-key` | Credential *SSH Username with private key* pour le compte de déploiement dédié sur le VPS. |
| `vps-known-hosts` | Credential *Secret file* avec la clé d’hôte SSH vérifiée auprès de l’administrateur. Pour un port personnalisé, utiliser la forme `[hôte]:port`. |

Le pipeline compile, exécute `mvn verify`, publie les résultats Surefire et Failsafe ainsi que la couverture JaCoCo, construit l’image et publie le tag du commit sur GHCR. Une erreur Maven invalide le build avant la construction d’image. Seule la branche `main` déclenche le déploiement. Le VPS récupère l’image sous son digest, redémarre le service, vérifie la sonde de disponibilité puis contrôle `/actuator/health` en HTTPS via le Nginx local. Jenkins répète le contrôle depuis son agent en passant par le DNS public.

### Exploitation et retour arrière

Depuis une session SSH sous le compte de déploiement dédié.

~~~sh
systemctl --user status affiliatelink.service
journalctl --user -u affiliatelink.service -f
readlink "$HOME/affiliatelink/current"
readlink "$HOME/affiliatelink/previous"
"$HOME/affiliatelink/bin/release" rollback https://affiliate.example.com
~~~

La commande de retour arrière est disponible après deux déploiements réussis. Lorsqu’une nouvelle version échoue au contrôle HTTPS, le script réactive la version qui tournait avant la tentative. PostgreSQL reste sur le même volume. Garder les images nécessaires dans GHCR et prévoir des sauvegardes avant les changements de schéma, car revenir à une image antérieure ne restaure pas les données ni le schéma.

Pour la démonstration, vérifier l’URL HTTPS depuis un autre poste, consulter les résultats et la couverture dans Jenkins, puis ouvrir un lien d’affiliation et envoyer un postback avec le JWT de la marque. Tester le redémarrage du conteneur `app` et constater sa relance via le journal systemd.
