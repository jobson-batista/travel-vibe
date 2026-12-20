#!/usr/bin/env bash
# Creates (or brings up to date) every AWS resource of production, with least privilege. Safe to run again.
#   INSTANCE_ID=i-... ./setup.sh          (region from AWS_REGION, default us-east-2)
# Needs credentials of an administrator (`aws login`). Prints only names, ids and the values GitHub needs.
set -euo pipefail
: "${INSTANCE_ID:?set INSTANCE_ID}"
REGION="${AWS_REGION:-us-east-2}"; export AWS_REGION="$REGION" AWS_PAGER=""
# As GitHub writes it in the OIDC token's "sub": owner and repository with their immutable ids, so a renamed or
# re-created account/repository with the same name can never deploy (CloudTrail shows it on a failed sign-in).
GITHUB_REPO=jobson-batista@51756630/travel-vibe@1504053209
ACCOUNT=$(aws sts get-caller-identity --query Account --output text)
BUCKET="travel-vibe-$ACCOUNT-$REGION"
REPO_NAME=travel-vibe
EC2_ROLE=travel-vibe-ec2
DEPLOY_ROLE=travel-vibe-github-deploy
POLICIES="$(cd "$(dirname "$0")" && pwd)/policies"
render() { sed -e "s/{{ACCOUNT}}/$ACCOUNT/g; s/{{REGION}}/$REGION/g; s/{{BUCKET}}/$BUCKET/g" \
  -e "s/{{REPO_NAME}}/$REPO_NAME/g; s/{{INSTANCE_ID}}/$INSTANCE_ID/g; s#{{GITHUB_REPO}}#$GITHUB_REPO#g" "$POLICIES/$1"; }

echo "== ECR"
aws ecr describe-repositories --repository-names "$REPO_NAME" >/dev/null 2>&1 ||
  aws ecr create-repository --repository-name "$REPO_NAME" --image-tag-mutability IMMUTABLE \
    --image-scanning-configuration scanOnPush=true --encryption-configuration encryptionType=AES256 >/dev/null
aws ecr put-lifecycle-policy --repository-name "$REPO_NAME" --lifecycle-policy-text "$(render ecr-lifecycle.json)" >/dev/null
REPOSITORY_URI=$(aws ecr describe-repositories --repository-names "$REPO_NAME" --query 'repositories[0].repositoryUri' --output text)

echo "== S3 $BUCKET"
if ! aws s3api head-bucket --bucket "$BUCKET" 2>/dev/null; then
  aws s3api create-bucket --bucket "$BUCKET" --create-bucket-configuration LocationConstraint="$REGION" >/dev/null
fi
aws s3api put-public-access-block --bucket "$BUCKET" --public-access-block-configuration \
  BlockPublicAcls=true,IgnorePublicAcls=true,BlockPublicPolicy=true,RestrictPublicBuckets=true
aws s3api put-bucket-encryption --bucket "$BUCKET" --server-side-encryption-configuration \
  '{"Rules":[{"ApplyServerSideEncryptionByDefault":{"SSEAlgorithm":"AES256"},"BucketKeyEnabled":true}]}'
aws s3api put-bucket-ownership-controls --bucket "$BUCKET" --ownership-controls 'Rules=[{ObjectOwnership=BucketOwnerEnforced}]'
aws s3api put-bucket-lifecycle-configuration --bucket "$BUCKET" --lifecycle-configuration "$(render s3-lifecycle.json)" >/dev/null
aws s3api put-bucket-policy --bucket "$BUCKET" --policy "$(render s3-bucket-policy.json)"

echo "== SSM parameter (database password)"
if ! aws ssm describe-parameters --parameter-filters Key=Name,Values=/travel-vibe/db-password \
     --query 'Parameters[0].Name' --output text | grep -q db-password; then
  # Generated here and sent straight to SSM: never printed or written to disk.
  aws ssm put-parameter --name /travel-vibe/db-password --type SecureString \
    --value "$(openssl rand -base64 36 | tr -d '/+=\n')" >/dev/null
fi

echo "== IAM role for the instance ($EC2_ROLE)"
aws iam get-role --role-name "$EC2_ROLE" >/dev/null 2>&1 ||
  aws iam create-role --role-name "$EC2_ROLE" --assume-role-policy-document "$(render ec2-trust.json)" >/dev/null
aws iam attach-role-policy --role-name "$EC2_ROLE" --policy-arn arn:aws:iam::aws:policy/AmazonSSMManagedInstanceCore
aws iam put-role-policy --role-name "$EC2_ROLE" --policy-name travel-vibe-app --policy-document "$(render ec2-policy.json)"
aws iam get-instance-profile --instance-profile-name "$EC2_ROLE" >/dev/null 2>&1 || {
  aws iam create-instance-profile --instance-profile-name "$EC2_ROLE" >/dev/null
  aws iam add-role-to-instance-profile --instance-profile-name "$EC2_ROLE" --role-name "$EC2_ROLE"
  sleep 10   # a new instance profile takes a moment to be usable
}
current=$(aws ec2 describe-iam-instance-profile-associations --filters Name=instance-id,Values="$INSTANCE_ID" \
  Name=state,Values=associated --query 'IamInstanceProfileAssociations[0].[AssociationId,IamInstanceProfile.Arn]' --output text)
if [ "$current" = "None" ] || [ -z "$current" ]; then
  aws ec2 associate-iam-instance-profile --instance-id "$INSTANCE_ID" --iam-instance-profile Name="$EC2_ROLE" >/dev/null
elif [[ "$current" != *"instance-profile/$EC2_ROLE" ]]; then
  aws ec2 replace-iam-instance-profile-association --association-id "${current%%[[:space:]]*}" \
    --iam-instance-profile Name="$EC2_ROLE" >/dev/null
fi

echo "== GitHub OIDC and deploy role ($DEPLOY_ROLE)"
OIDC_ARN="arn:aws:iam::$ACCOUNT:oidc-provider/token.actions.githubusercontent.com"
aws iam get-open-id-connect-provider --open-id-connect-provider-arn "$OIDC_ARN" >/dev/null 2>&1 ||
  aws iam create-open-id-connect-provider --url https://token.actions.githubusercontent.com \
    --client-id-list sts.amazonaws.com >/dev/null
aws iam get-role --role-name "$DEPLOY_ROLE" >/dev/null 2>&1 ||
  aws iam create-role --role-name "$DEPLOY_ROLE" --max-session-duration 3600 \
    --assume-role-policy-document "$(render github-trust.json)" >/dev/null
aws iam update-assume-role-policy --role-name "$DEPLOY_ROLE" --policy-document "$(render github-trust.json)"
aws iam put-role-policy --role-name "$DEPLOY_ROLE" --policy-name travel-vibe-deploy --policy-document "$(render github-deploy-policy.json)"

echo "== Security group: only 80 and 443 from the internet"
for sg in $(aws ec2 describe-instances --instance-ids "$INSTANCE_ID" \
            --query 'Reservations[0].Instances[0].SecurityGroups[].GroupId' --output text); do
  ssh_rules=$(aws ec2 describe-security-group-rules --filters Name=group-id,Values="$sg" \
    --query 'SecurityGroupRules[?!IsEgress && FromPort==`22`].SecurityGroupRuleId' --output text)
  [ -n "$ssh_rules" ] && aws ec2 revoke-security-group-ingress --group-id "$sg" --security-group-rule-ids $ssh_rules >/dev/null
  for rule in tcp:80 tcp:443 udp:443; do
    aws ec2 authorize-security-group-ingress --group-id "$sg" --ip-permissions \
      "IpProtocol=${rule%%:*},FromPort=${rule##*:},ToPort=${rule##*:},IpRanges=[{CidrIp=0.0.0.0/0}],Ipv6Ranges=[{CidrIpv6=::/0}]" \
      >/dev/null 2>&1 || true   # already there
  done
done

echo "== Elastic IP"
EIP=$(aws ec2 describe-addresses --filters Name=tag:Name,Values=travel-vibe --query 'Addresses[0].PublicIp' --output text)
if [ "$EIP" = "None" ]; then
  alloc=$(aws ec2 allocate-address --domain vpc \
    --tag-specifications 'ResourceType=elastic-ip,Tags=[{Key=Name,Value=travel-vibe}]' --query AllocationId --output text)
  aws ec2 associate-address --instance-id "$INSTANCE_ID" --allocation-id "$alloc" >/dev/null
  EIP=$(aws ec2 describe-addresses --allocation-ids "$alloc" --query 'Addresses[0].PublicIp' --output text)
fi

cat <<OUT

Pronto. Variáveis do repositório no GitHub (Settings → Secrets and variables → Actions → Variables):
  AWS_REGION=$REGION
  AWS_DEPLOY_ROLE_ARN=arn:aws:iam::$ACCOUNT:role/$DEPLOY_ROLE
  ECR_REPOSITORY=$REPOSITORY_URI
  DEPLOY_BUCKET=$BUCKET
  EC2_INSTANCE_ID=$INSTANCE_ID
DNS (Cloudflare, só DNS, nuvem cinza): A  tv  →  $EIP
OUT
