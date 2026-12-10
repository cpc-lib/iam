#!/bin/bash
# Demo accounts are opt-in. Production must bootstrap its first tenant admin
# through POST /api/v1/auth/bootstrap with a strong initial password.
set -euo pipefail

if [ "${IAM_SEED_DEMO_ACCOUNTS:-false}" != "true" ]; then
  echo "Skipping demo seed accounts; set IAM_SEED_DEMO_ACCOUNTS=true to enable."
  exit 0
fi

mysql --protocol=socket -uroot -p"${MYSQL_ROOT_PASSWORD}" \
  < /docker-entrypoint-initdb.d/02-seed-demo-data.sql.in
