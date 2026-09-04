#!/bin/bash
# Creates the 4 domain topics + a .DLT sibling for each. Idempotent (--if-not-exists).
set -euo pipefail

BOOTSTRAP="${BOOTSTRAP:-kafka:29092}"
PARTITIONS="${PARTITIONS:-3}"
RF="${RF:-1}"
TOPICS="order-events inventory-events payment-events recovery-events"

echo "waiting for broker at ${BOOTSTRAP} ..."
for i in $(seq 1 30); do
  if /opt/kafka/bin/kafka-broker-api-versions.sh --bootstrap-server "${BOOTSTRAP}" >/dev/null 2>&1; then
    break
  fi
  sleep 2
done

for t in ${TOPICS}; do
  for name in "${t}" "${t}.DLT"; do
    /opt/kafka/bin/kafka-topics.sh --bootstrap-server "${BOOTSTRAP}" \
      --create --if-not-exists \
      --topic "${name}" \
      --partitions "${PARTITIONS}" \
      --replication-factor "${RF}"
    echo "  ok: ${name}"
  done
done

echo "--- topics ---"
/opt/kafka/bin/kafka-topics.sh --bootstrap-server "${BOOTSTRAP}" --list
echo "kafka-init done."
