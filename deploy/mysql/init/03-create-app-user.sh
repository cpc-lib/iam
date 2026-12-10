#!/bin/bash
# Creates the least-privilege application account used by all IAM services.
# Root remains local-only (MYSQL_ROOT_HOST defaults to 127.0.0.1); services
# authenticate as iam_app with privileges limited to the nine service schemas.
set -euo pipefail

if [ -z "${IAM_DB_PASSWORD:-}" ]; then
  echo "IAM_DB_PASSWORD must be set" >&2
  exit 1
fi

escaped_password=${IAM_DB_PASSWORD//\'/\'\'}

mysql --protocol=socket -uroot -p"${MYSQL_ROOT_PASSWORD}" <<SQL
CREATE USER IF NOT EXISTS 'iam_app'@'%' IDENTIFIED BY '${escaped_password}';
ALTER USER 'iam_app'@'%' IDENTIFIED BY '${escaped_password}';
GRANT ALL PRIVILEGES ON \`iam_auth\`.* TO 'iam_app'@'%';
GRANT ALL PRIVILEGES ON \`iam_identity\`.* TO 'iam_app'@'%';
GRANT ALL PRIVILEGES ON \`iam_organization\`.* TO 'iam_app'@'%';
GRANT ALL PRIVILEGES ON \`iam_authorization\`.* TO 'iam_app'@'%';
GRANT ALL PRIVILEGES ON \`iam_sharing\`.* TO 'iam_app'@'%';
GRANT ALL PRIVILEGES ON \`iam_file\`.* TO 'iam_app'@'%';
GRANT ALL PRIVILEGES ON \`iam_audit\`.* TO 'iam_app'@'%';
GRANT ALL PRIVILEGES ON \`iam_job\`.* TO 'iam_app'@'%';
GRANT ALL PRIVILEGES ON \`iam_workflow\`.* TO 'iam_app'@'%';
FLUSH PRIVILEGES;
SQL
