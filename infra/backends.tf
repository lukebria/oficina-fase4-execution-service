# ==============================================================================
# BACKEND (state remoto)
# ==============================================================================
# Mesmo bucket por conta dos outros repositórios (oficina-mvp-tfstate-<conta>, plano 18), com key própria.
# O bucket não fica fixo: é calculado das credenciais por scripts/state-bucket.sh e passado no init.
#   Local: terraform -chdir=infra init -backend-config="bucket=$(scripts/state-bucket.sh)"
# Lock: tabela oficina-fase4-tf-lock, criada pelo oficina-fase4-infra-k8s (que sobe antes de qualquer serviço).
# ==============================================================================

terraform {
  backend "s3" {
    key            = "oficina-fase4/execution-service/terraform.tfstate"
    region         = "us-east-1"
    encrypt        = true
    dynamodb_table = "oficina-fase4-tf-lock"
  }
}
