#!/bin/bash
# Lets the release build of one GitHub repository upload to Google Play, without a key that could be stolen.
# Run it once in Google Cloud Shell (https://shell.cloud.google.com), signed in as the owner of the project:
#
#   bash play_access.sh <project id> <number of the repository>
#
# It can run again: what is there already stays. docs/play/publishing.md says what comes before and after.
set -euo pipefail
[ $# = 2 ] && [[ $2 =~ ^[0-9]+$ ]] || { sed -n 2,7p "$0"; exit 2; }
PROJECT=$1 REPOSITORY=$2 POOL=github PROVIDER=release NAME=play-publisher
ACCOUNT=$NAME@$PROJECT.iam.gserviceaccount.com
NUMBER=$(gcloud projects describe "$PROJECT" --format='value(projectNumber)')

echo "1 of 4: the services of Google that are needed"
gcloud services enable androidpublisher.googleapis.com iam.googleapis.com iamcredentials.googleapis.com \
  sts.googleapis.com --project "$PROJECT"

echo "2 of 4: an account for the release build. It has no rights in the project and no key"
gcloud iam service-accounts describe "$ACCOUNT" --project "$PROJECT" > /dev/null 2>&1 ||
  gcloud iam service-accounts create "$NAME" --project "$PROJECT" --display-name "Uploads to Google Play"

echo "3 of 4: whom Google believes: this repository, in its environment 'play', on main or a tag that begins with v"
RULE="assertion.repository_id == '$REPOSITORY' && assertion.environment == 'play' && (assertion.ref == 'refs/heads/main' || assertion.ref.startsWith('refs/tags/v'))"
MAPPING="google.subject=assertion.sub,attribute.repository_id=assertion.repository_id"
gcloud iam workload-identity-pools describe $POOL --project "$PROJECT" --location global > /dev/null 2>&1 ||
  gcloud iam workload-identity-pools create $POOL --project "$PROJECT" --location global --display-name "GitHub"
ACTION=create-oidc
gcloud iam workload-identity-pools providers describe $PROVIDER --project "$PROJECT" --location global \
  --workload-identity-pool $POOL > /dev/null 2>&1 && ACTION=update-oidc
gcloud iam workload-identity-pools providers $ACTION $PROVIDER --project "$PROJECT" --location global \
  --workload-identity-pool $POOL --issuer-uri "https://token.actions.githubusercontent.com" \
  --attribute-mapping "$MAPPING" --attribute-condition "$RULE"

echo "4 of 4: this repository may use the account"
# A new account is not known everywhere at once
for try in 1 2 3 4 5; do
  gcloud iam service-accounts add-iam-policy-binding "$ACCOUNT" --project "$PROJECT" --role roles/iam.workloadIdentityUser \
    --member "principalSet://iam.googleapis.com/projects/$NUMBER/locations/global/workloadIdentityPools/$POOL/attribute.repository_id/$REPOSITORY" \
    > /dev/null && break
  [ "$try" = 5 ] && exit 1
  sleep 10
done

cat <<END

Done. These two are not secret.

In the Play Console, under Users and permissions, invite this user, for this app only:
  $ACCOUNT

On GitHub, under Settings > Secrets and variables > Actions > Variables, add:
  PLAY_SERVICE_ACCOUNT   $ACCOUNT
  PLAY_PROVIDER          projects/$NUMBER/locations/global/workloadIdentityPools/$POOL/providers/$PROVIDER
END
