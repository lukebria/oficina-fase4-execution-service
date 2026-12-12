locals {
  # Mesmo padrão de tags dos outros repositórios: tudo filtrável no Tag Editor por Project = oficina-fase4.
  common_tags = {
    Project    = var.project_name
    Repository = "oficina-fase4-execution-service"
    Component  = var.service_name
    ManagedBy  = "terraform"
    Course     = "FIAP POSTECH 12SOAT - Tech Challenge Fase 4"
  }
}

# DynamoDB (decisão 4: o NoSQL do projeto), um conjunto de tabelas por ambiente. O prefixo é o
# DYNAMODB_TABLE_PREFIX do app: oficina-fase4-execution-<env>.
module "dynamodb" {
  source   = "./modules/dynamodb"
  for_each = toset(var.environments)

  table_prefix = "${var.project_name}-execution-${each.key}"
  environment  = each.key
}

# Fila de comandos do orquestrador (+ DLQ), uma por ambiente. A fila de respostas é do OS Service.
module "messaging" {
  source   = "./modules/messaging"
  for_each = toset(var.environments)

  project_name                        = var.project_name
  environment                         = each.key
  commands_visibility_timeout_seconds = var.commands_visibility_timeout_seconds
  commands_max_receive_count          = var.commands_max_receive_count
}
