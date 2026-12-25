#!/usr/bin/env bash
set -euo pipefail
umask 077

cd "$HOME/affiliatelink"
export XDG_RUNTIME_DIR
XDG_RUNTIME_DIR="/run/user/$(id -u)"
export DOCKER_HOST="unix://$XDG_RUNTIME_DIR/docker.sock"

mkdir -p releases
exec 9>release.lock
flock -x 9
staging=
trap 'if [[ -n $staging ]]; then rm -f -- "$staging/compose.yaml" "$staging/release.env"; rmdir -- "$staging"; fi' EXIT

check_url() {
    [[ $1 =~ ^https://[a-zA-Z0-9.-]+$ ]]
}

activate() {
    ln -sfn "$1" .current-next
    mv -Tf .current-next current
}

health() {
    local endpoint=$1
    for attempt in {1..45}; do
        if systemctl --user is-active --quiet affiliatelink.service &&
            docker compose -p affiliatelink --env-file .env --env-file current/release.env \
                -f current/compose.yaml exec -T app curl --fail --silent --max-time 4 \
                http://127.0.0.1:8081/actuator/health/readiness |
            jq -e '.status == "UP"' >/dev/null &&
            curl --fail --silent --max-time 4 --resolve "${endpoint#https://}:443:127.0.0.1" \
                "$endpoint/actuator/health" |
            jq -e '.status == "UP"' >/dev/null; then
            return 0
        fi
        sleep 3
    done
    return 1
}

case "${1:-}" in
    deploy)
        [[ $# == 4 && $2 =~ ^[0-9a-f]{40}$ ]]
        [[ $3 =~ ^ghcr[.]io/[a-z0-9][a-z0-9-]*/affiliatelink@sha256:([a-f0-9]{64})$ ]]
        digest=${BASH_REMATCH[1]}
        check_url "$4"
        url=$4
        candidate="releases/$2-$digest"
        staging=$(mktemp -d releases/.incoming.XXXXXXXX)
        cat > "$staging/compose.yaml"
        printf 'APP_IMAGE=%s\n' "$3" > "$staging/release.env"

        docker compose -p affiliatelink --env-file .env --env-file "$staging/release.env" \
            -f "$staging/compose.yaml" pull db app
        if [[ -d $candidate ]]; then
            cmp "$staging/compose.yaml" "$candidate/compose.yaml"
            cmp "$staging/release.env" "$candidate/release.env"
        else
            mv -T "$staging" "$candidate"
            staging=
        fi
        ;;
    rollback)
        [[ $# == 2 && -L previous ]]
        check_url "$2"
        url=$2
        candidate=$(readlink previous)
        ;;
    *)
        printf 'Usage: %s deploy COMMIT IMAGE HTTPS_URL | rollback HTTPS_URL\n' "$0" >&2
        exit 2
        ;;
esac

original=$(readlink current || true)
systemctl --user stop affiliatelink.service
if activate "$candidate" && systemctl --user start affiliatelink.service && health "$url"; then
    if [[ -n $original && $original != "$candidate" ]]; then
        ln -sfn "$original" previous
    fi
    printf 'Release active: %s\n' "$candidate"
    exit 0
fi

printf 'Health check failed for %s\n' "$candidate" >&2
systemctl --user stop affiliatelink.service
if [[ -n $original ]]; then
    activate "$original"
    systemctl --user start affiliatelink.service
    if health "$url"; then
        printf 'Restored: %s\n' "$original" >&2
    else
        printf 'Health check also failed after restoring %s\n' "$original" >&2
    fi
else
    rm -f current
fi
exit 1
