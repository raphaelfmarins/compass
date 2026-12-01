# Customer onboarding

How to add a customer whose people sign in with Google Workspace, until a customer admin UI exists (P3). Worked
example: **Mawe** (`mawe.io`). Decisions: `docs/architecture-decisions.md` (Customer configuration, Directory roles,
Admin and Manager).

## What a customer is

One secret-free file per customer, `config/customers/<id>.yml`, reviewed in a pull request:

```yaml
id: mawe                        # company id: lowercase letters, digits and "-"; the file is named <id>.yml
name: Mawe
emailDomains: [mawe.io]         # who signs in to this company (Google sign-in for a google directory)
adminGroups: [admin@mawe.io]    # Google groups whose members are Admins
directory:
  provider: google              # google | configured (demo groups in the backend's application.yml)
  customer: my_customer         # the Workspace customer; my_customer = the admin subject's own (default)
  credentialsSecret: compass/directory/mawe   # Secrets Manager secret: service-account key + admin subject (google only)
```

The Workspace admin the service account acts as (`adminSubject`) is a person's email, so it is not in the public
repository: it lives in the customer's secret with the key (below). `directory.adminSubject` in the customer file is
still read, but only when the secret has none.

Who reads it:

- **Terraform** (`infra/terraform/customers.tf`): the pre-token Lambda's email domain → company mapping, the auth
  service's Google sign-in domains (`AUTH_FEDERATED_DOMAINS`), and one empty Secrets Manager secret per Google
  customer, readable only by the api and workers.
- **Backend**: packaged into the image; each company's directory and admin groups. Roles are re-read from the
  directory at every sign-in and every 6 h: admin-group members are **Admin**, members of the manager groups the
  customer's Admins enable in Settings are **Manager**; a person can be both (they land in Admin and switch from the
  account menu).

A change to a customer file is a backend and infra change: bump the backend version in the same pull request
(`docs/deploy.md`). The key and the admin subject never go in Git or in Terraform.

### The directory secret

`credentialsSecret` holds one JSON object:

```json
{
  "adminSubject": "workspace-admin@mawe.io",
  "serviceAccountKey": { "type": "service_account", "client_email": "...", "private_key": "...", "...": "..." }
}
```

- `adminSubject`: a Workspace **super admin's own account** (a person, never a group) that the service account acts
  as through domain-wide delegation. It only reads groups and never signs in to Compass.
- `serviceAccountKey`: the service account's JSON key file, as Google downloads it.

A plain key file (`"type": "service_account"` at the top level) is still accepted, with `adminSubject` from the
customer file. A secret that is not JSON, has no key, or has no admin subject (in it or in the customer file) makes
the directory unavailable; the logs name the company, `InvalidDirectorySecretException` and the problem (e.g.
`problem=The directory secret has no adminSubject, nor has the customer file`), never the content.

## Steps

### 1. Add the customer file (pull request)

1. Create `config/customers/mawe.yml` (above). Until the secret is stored (step 4.3), the directory answers with
   errors and nobody at Mawe gets a role.
2. Bump `version` in `backend/build.gradle.kts`.
3. Merge. On `main`, Terraform creates the empty secret `compass/directory/mawe`, maps `mawe.io` to `mawe` and sends
   `mawe.io` users to Google sign-in; the backend redeploys with the file.

### 2. Google Cloud: OAuth consent screen (Compass's project)

Mawe's people sign in through the Compass Google OAuth client (`compass/google-oauth`, the Cognito Google IdP).

1. Google Cloud console → **APIs & Services → OAuth consent screen**: user type **External**.
2. While the app is in **Testing**, add each Mawe person who will sign in as a **test user** (up to 100). Publish the
   app (In production) to let everyone at `mawe.io` in.
3. The OAuth client (Web application) must list the Cognito domain as an authorized JavaScript origin and its
   `/oauth2/idpresponse` URL as an authorized redirect URI (`terraform output -raw google_redirect_uri`, e.g.
   `https://compass-voxa.auth.us-east-1.amazoncognito.com/oauth2/idpresponse`); otherwise Google answers
   `Error 400: redirect_uri_mismatch`. After creating or changing the client, store it with
   `infra/terraform/scripts/load-secrets.sh` (reads `GOOGLE_CLIENT_ID`/`GOOGLE_CLIENT_SECRET` from `.env`) and run a
   Terraform apply so Cognito uses it.

### 3. Google Cloud: the directory service account

1. In the Compass Google Cloud project, enable the **Admin SDK API**.
2. **IAM & Admin → Service accounts → Create**: e.g. `compass-directory-mawe`. No project roles.
3. Open it → **Keys → Add key → JSON**. Keep the file outside the repository and only until it is stored. If Google
   says key creation is disabled, the organization enforces both `iam.disableServiceAccountKeyCreation` and
   `iam-managed.disableServiceAccountKeyCreation`: an Organization Policy Administrator overrides **both** on this
   project only (Override parent's policy, enforcement off), then waits a few minutes. Note the service account's **Client ID**
   (a number, on its Details tab).

### 4. Mawe's Workspace admin: domain-wide delegation

Done by a Mawe super admin at admin.google.com:

1. **Security → Access and data control → API controls → Manage domain-wide delegation → Add new**.
2. Client ID: the service account's Client ID. OAuth scopes (read-only, exactly these):
   `https://www.googleapis.com/auth/admin.directory.group.readonly,https://www.googleapis.com/auth/admin.directory.group.member.readonly`
3. Store the admin subject (a Mawe super admin's email, see "The directory secret") and the key in the customer's
   secret with AWS credentials of the Compass account, from outside the repository, then delete the local key file.
   The secret is built on the fly and piped, so it never touches the disk:

   ```sh
   jq -n --arg s "<admin email>" --slurpfile k /path/key.json '{adminSubject:$s, serviceAccountKey:$k[0]}' \
     | aws secretsmanager put-secret-value --secret-id compass/directory/mawe --secret-string file:///dev/stdin
   rm /path/key.json
   ```

   The api and workers read the key once per process: if they were already running for Mawe, force a new deployment
   of both (`aws ecs update-service --cluster compass --service api --force-new-deployment`, same for `workers`).
4. Make sure the admin group (`admin@mawe.io`) exists and holds Mawe's HR admins (nested groups count).

### 5. First sign-in and roles

1. A member of `admin@mawe.io` opens https://compass.vox-a.ai and signs in with Google. They land in Admin.
2. In **Settings**, they enable the Google groups that define managers. Members show as Invited and become Active
   after their first access.
3. Someone in both an admin group and an enabled manager group lands in Admin and sees **Admin / Manager** in the
   account menu; switching to Manager goes through Welcome (language and location) first.

### 6. Verify

- `GET /api/me/roles` (Postman, "Me · roles", with the person's token) returns `ADMIN` and/or `MANAGER`.
- Admin → Settings → Add group lists Mawe's groups (proves the key, delegation and admin subject).
- CloudWatch logs of api and workers: no `event=directory_unavailable`, `event=directory_role_check_failed`,
  `event=directory_membership_rejected` (a group that does not exist, e.g. a typo in `adminGroups`) or
  `event=access_sync_failed` for `company=mawe`.

## Troubleshooting

| Symptom | Cause |
|---|---|
| Sign-in fails with "no access" before reaching Google | `mawe.io` not in a customer file, or Terraform not applied yet |
| Google says the app is not verified or blocks the user | Consent screen in Testing and the user is not a test user |
| Signed in, but Compass shows no Admin or Manager app | Not in `adminGroups` nor in an enabled manager group, or the directory is unavailable (logs) |
| First sign-in or Settings → Add group answers "unavailable" (503 `DIRECTORY_UNAVAILABLE`) | Secret empty or malformed (`InvalidDirectorySecretException` in the logs), delegation scopes or Client ID wrong, Admin SDK API off, or `adminSubject` not a super admin (or a group) |
| A role change in Google is not visible yet | Roles refresh at the next sign-in or the next 6 h sync |
