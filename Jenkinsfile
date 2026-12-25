pipeline {
    agent { label 'linux-docker' }

    options {
        disableConcurrentBuilds()
        skipDefaultCheckout()
        timeout(time: 30, unit: 'MINUTES')
    }

    stages {
        stage('Build') {
            steps {
                deleteDir()
                checkout scm
                sh 'mvn -B -ntp -DskipTests compile'
            }
        }

        stage('Tests') {
            steps {
                sh 'mvn -B -ntp verify'
            }
            post {
                always {
                    junit testResults: 'target/surefire-reports/TEST-*.xml,target/failsafe-reports/TEST-*.xml',
                          allowEmptyResults: true
                    script {
                        if (!fileExists('target/site/jacoco/jacoco.xml') && fileExists('target/jacoco.exec')) {
                            sh returnStatus: true, script: 'mvn -B -ntp jacoco:report'
                        }
                        if (fileExists('target/site/jacoco/jacoco.xml')) {
                            recordCoverage tools: [[parser: 'JACOCO', pattern: 'target/site/jacoco/jacoco.xml']]
                        }
                    }
                }
            }
        }

        stage('Image') {
            steps {
                sh 'docker build --platform linux/amd64 --tag "affiliatelink:$(git rev-parse HEAD)" .'
            }
        }

        stage('Publication GHCR') {
            steps {
                withCredentials([usernamePassword(credentialsId: 'ghcr-push',
                    usernameVariable: 'GHCR_USER', passwordVariable: 'GHCR_TOKEN')]) {
                    sh '''#!/usr/bin/env bash
set +x
set -euo pipefail
: "${GHCR_IMAGE:?}"
[[ $GHCR_IMAGE =~ ^ghcr[.]io/[a-z0-9][a-z0-9-]*/affiliatelink$ ]]
commit=$(git rev-parse HEAD)
tag="$GHCR_IMAGE:$commit"
export DOCKER_CONFIG
DOCKER_CONFIG=$(mktemp -d)
trap 'rm -f "$DOCKER_CONFIG/config.json"; rmdir "$DOCKER_CONFIG"' EXIT
printf '%s\n' "$GHCR_TOKEN" | docker login ghcr.io --username "$GHCR_USER" --password-stdin
docker tag "affiliatelink:$commit" "$tag"
docker push "$tag" | tee target/registry-push.log
digest=$(awk '$2 == "digest:" && $4 == "size:" { print $3 }' target/registry-push.log)
[[ $digest =~ ^sha256:[a-f0-9]{64}$ ]]
printf '%s@%s\n' "$GHCR_IMAGE" "$digest" > target/release-image
'''
                }
            }
        }

        stage('Déploiement VPS') {
            when { branch 'main' }
            steps {
                withCredentials([
                    sshUserPrivateKey(credentialsId: 'vps-deploy-key', keyFileVariable: 'DEPLOY_KEY',
                        usernameVariable: 'DEPLOY_USER'),
                    file(credentialsId: 'vps-known-hosts', variable: 'KNOWN_HOSTS')
                ]) {
                    sh '''#!/usr/bin/env bash
set +x
set -euo pipefail
: "${DEPLOY_HOST:?}" "${PRODUCTION_URL:?}"
[[ $DEPLOY_USER =~ ^[a-z_][a-z0-9_-]*$ ]]
[[ $DEPLOY_HOST =~ ^[a-zA-Z0-9.-]+$ && $DEPLOY_HOST != -* ]]
port=${DEPLOY_PORT:-22}
[[ $port =~ ^[1-9][0-9]{0,4}$ ]]
(( port <= 65535 ))
[[ $PRODUCTION_URL =~ ^https://[a-zA-Z0-9.-]+$ ]]
commit=$(git rev-parse HEAD)
image=$(cat target/release-image)
[[ $image =~ ^ghcr[.]io/[a-z0-9][a-z0-9-]*/affiliatelink@sha256:[a-f0-9]{64}$ ]]

ssh -p "$port" -i "$DEPLOY_KEY" -o IdentitiesOnly=yes -o BatchMode=yes -o ConnectTimeout=10 \
    -o StrictHostKeyChecking=yes -o UserKnownHostsFile="$KNOWN_HOSTS" \
    "$DEPLOY_USER@$DEPLOY_HOST" \
    ./affiliatelink/bin/release deploy "$commit" "$image" "$PRODUCTION_URL" < compose.yaml

curl --fail --silent --show-error --max-time 15 "$PRODUCTION_URL/actuator/health" |
    jq -e '.status == "UP"'
'''
                }
            }
        }
    }
}
