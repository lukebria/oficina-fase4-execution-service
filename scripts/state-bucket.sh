#!/usr/bin/env bash
# Plano 18: o bucket do Terraform state é por conta AWS (oficina-mvp-tfstate-<conta>), calculado das credenciais -
# assim cada integrante sobe o ambiente no próprio Learner Lab sem editar código nem gravar variables no GitHub.
# Uso: scripts/state-bucket.sh   -> imprime o nome do bucket (cópia do oficina-fase4-infra-k8s; aqui nunca se usa --create:
# quem cria o bucket é o infra-k8s, que sobe primeiro)
#   --create: cria o bucket se ainda não existir (só o oficina-fase4-infra-k8s, que é o primeiro a subir, usa).
# Fase 4: reaproveita o bucket da Fase 3 (mesmo nome por conta); cada repo usa uma key própria oficina-fase4/...
set -euo pipefail
ACCOUNT=$(aws sts get-caller-identity --query Account --output text)
BUCKET="oficina-mvp-tfstate-${ACCOUNT}"
if ! aws s3api head-bucket --bucket "$BUCKET" >/dev/null 2>&1; then
  if [ "${1:-}" != "--create" ]; then
    echo "::error::Bucket de state $BUCKET não existe nesta conta. Suba o oficina-fase4-infra-k8s primeiro (ele cria o bucket)." >&2
    exit 1
  fi
  aws s3api create-bucket --bucket "$BUCKET" --region us-east-1 >/dev/null
  aws s3api put-bucket-versioning --bucket "$BUCKET" --versioning-configuration Status=Enabled
  aws s3api put-public-access-block --bucket "$BUCKET" --public-access-block-configuration \
    BlockPublicAcls=true,IgnorePublicAcls=true,BlockPublicPolicy=true,RestrictPublicBuckets=true
  aws s3api put-bucket-tagging --bucket "$BUCKET" --tagging \
    'TagSet=[{Key=Project,Value=oficina-mvp},{Key=Name,Value=oficina-mvp-tfstate},{Key=Description,Value=Terraform state dos repos de infra Fase 3 e Fase 4},{Key=ManagedBy,Value=oficina-mvp-infra-iac workflow}]'
  echo "Bucket de state criado: $BUCKET" >&2
fi
echo "$BUCKET"
