#!/usr/bin/env bash
# One-command control for the Ultimate E-commerce stack.
#   ./run.sh up        full stack (infra + 3 backends + paysave dashboard + kafka-ui) then seed
#   ./run.sh core      low-RAM: infra + 3 backends only
#   ./run.sh seed      (re)run the three seed endpoints
#   ./run.sh down       stop + remove
#   ./run.sh logs [svc] tail logs
#   ./run.sh ps         status
set -euo pipefail
cd "$(dirname "$0")"

COMPOSE="docker compose"
[ -f .env ] || { echo "creating .env from .env.example"; cp .env.example .env; }

ECOM=${ECOMMERCE_SERVICE_PORT:-8082}
BANK=${BANK_PAYMENT_SERVICE_PORT:-8083}
PAY=${PAYSAVE_BACKEND_PORT:-8081}

wait_healthy () {
  echo "waiting for services to report healthy (up to ~180s)..."
  for _ in $(seq 1 60); do
    if $COMPOSE ps --format '{{.Service}} {{.Health}}' 2>/dev/null | grep -E 'ecommerce-service|bank-payment-service|paysave-backend' | grep -qv healthy; then
      sleep 3
    else
      echo "all backends healthy."; return 0
    fi
  done
  echo "WARNING: not all services healthy yet; seeding may fail — retry './run.sh seed' shortly."
}

seed () {
  echo "== seeding ecommerce catalog =="
  curl -fsS -X POST "http://localhost:${ECOM}/api/dev/seed" && echo || echo "  (ecommerce seed failed - is it up?)"
  echo "== seeding bank demo accounts (A0001 funded, A0002 under-funded) =="
  curl -fsS -X POST "http://localhost:${BANK}/dev/seed" && echo || echo "  (bank seed failed - is it up?)"
  echo "== seeding paysave demo batch =="
  TOKEN=$(curl -fsS -X POST "http://localhost:${PAY}/api/auth/login" \
      -H 'Content-Type: application/json' \
      -d '{"username":"admin","password":"admin123"}' | sed -n 's/.*"token":"\([^"]*\)".*/\1/p') || true
  if [ -n "${TOKEN:-}" ]; then
    curl -fsS -X POST "http://localhost:${PAY}/api/seed" -H "Authorization: Bearer ${TOKEN}" >/dev/null && echo "  paysave seeded" || echo "  (paysave seed failed)"
  else
    echo "  (couldn't get a paysave token - skip; the pipeline still works from live PaymentFailed events)"
  fi
}

urls () {
  cat <<EOF

  ───────────────────────────────────────────────
   Storefront             http://localhost:${ECOMMERCE_STOREFRONT_PORT:-5174}
   Bank Console           http://localhost:${BANK}/console   (open an account, add funds)
   paysave dashboard      http://localhost:${PAY}      (admin / admin123)
   Kafka UI               http://localhost:${KAFKA_UI_PORT:-8090}
   ecommerce API          http://localhost:${ECOM}/api
   bank API               http://localhost:${BANK}
   paysave API            http://localhost:${PAY}/api
   event stream (SSE)     http://localhost:${ECOM}/api/events/stream
  ───────────────────────────────────────────────
EOF
}

case "${1:-up}" in
  up)    $COMPOSE --profile full up --build -d; wait_healthy; seed; urls; u="http://localhost:${ECOMMERCE_STOREFRONT_PORT:-5174}/apps"; { command -v xdg-open >/dev/null && xdg-open "$u"; } || { command -v open >/dev/null && open "$u"; } || echo "Choose an app: $u" ;;
  core)  $COMPOSE up --build -d; wait_healthy; seed; urls ;;
  seed)  seed ;;
  qa)    node infra/qa/e2e.mjs && node infra/qa/loadtest.mjs ;;
  down)  $COMPOSE --profile full --profile observability down ;;
  logs)  shift; $COMPOSE logs -f "${@:-}" ;;
  ps)    $COMPOSE ps ;;
  *)     echo "usage: ./run.sh {up|core|seed|qa|down|logs [svc]|ps}"; exit 1 ;;
esac
