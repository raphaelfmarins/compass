#!/usr/bin/env bash
# Generates passwords for the demo users, stores them in Secrets Manager (compass/demo-users) and sets them
# in Cognito. Passwords never reach Terraform state or the terminal. Re-running rotates them.
# Read them with: aws secretsmanager get-secret-value --secret-id compass/demo-users --query SecretString
set -euo pipefail

region="${AWS_REGION:-us-east-1}"
name="compass/demo-users"
pool_id="$(terraform output -raw user_pool_id)"

generate() { python3 -c 'import secrets, string; a = string.ascii_letters + string.digits; print("Cd7" + "".join(secrets.choice(a) for _ in range(21)))'; }

admin_password="$(generate)"
manager_password="$(generate)"

payload="$(ADMIN="$admin_password" MANAGER="$manager_password" python3 -c '
import json, os
print(json.dumps({"admin@varanda.example": os.environ["ADMIN"], "manager@varanda.example": os.environ["MANAGER"]}))')"

if aws secretsmanager describe-secret --region "$region" --secret-id "$name" >/dev/null 2>&1; then
  printf '%s' "$payload" | aws secretsmanager put-secret-value --region "$region" --secret-id "$name" --secret-string file:///dev/stdin >/dev/null
else
  printf '%s' "$payload" | aws secretsmanager create-secret --region "$region" --name "$name" \
    --description "Passwords of the Compass demo users" --secret-string file:///dev/stdin >/dev/null
fi

# admin-set-user-password takes the password as an argument; pass it through a JSON input file instead.
set_password() {
  local file
  file="$(mktemp)"
  trap 'rm -f "$file"' RETURN
  USERNAME="$1" PASSWORD="$2" POOL="$pool_id" python3 -c '
import json, os
print(json.dumps({"UserPoolId": os.environ["POOL"], "Username": os.environ["USERNAME"], "Password": os.environ["PASSWORD"], "Permanent": True}))' > "$file"
  aws cognito-idp admin-set-user-password --region "$region" --cli-input-json "file://$file"
}

set_password admin@varanda.example "$admin_password"
set_password manager@varanda.example "$manager_password"
echo "Demo passwords set and stored in $name"
