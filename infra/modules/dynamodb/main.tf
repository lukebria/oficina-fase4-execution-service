# ==============================================================================
# TABELAS DO EXECUTION SERVICE DE UM AMBIENTE (plano 06)
# ==============================================================================
# Mesmas chaves e índices que o app cria no DynamoDB Local (ProvisionedTable de cada adapter). On-demand (sem custo
# parado), criptografia com chave gerenciada pela AWS e PITR ligado (recuperação a um ponto no tempo, custo pequeno
# no volume do projeto).
# ==============================================================================

# Catálogo de serviços e peças, com o estoque (escritas condicionais na reserva).
resource "aws_dynamodb_table" "catalog" {
  name         = "${var.table_prefix}-catalog"
  billing_mode = "PAY_PER_REQUEST"
  hash_key     = "id"

  attribute {
    name = "id"
    type = "S"
  }

  server_side_encryption {
    enabled = true
  }

  point_in_time_recovery {
    enabled = true
  }

  tags = {
    Name        = "${var.table_prefix}-catalog"
    Description = "Catalogo de servicos e pecas com estoque - ${var.environment}"
  }
}

# OS no Execution (fila do mecânico, diagnóstico, reserva). Índice status-updatedAt = fila por status.
resource "aws_dynamodb_table" "work_orders" {
  name         = "${var.table_prefix}-work-orders"
  billing_mode = "PAY_PER_REQUEST"
  hash_key     = "osId"

  attribute {
    name = "osId"
    type = "N"
  }

  attribute {
    name = "status"
    type = "S"
  }

  attribute {
    name = "updatedAt"
    type = "S"
  }

  global_secondary_index {
    name            = "status-updatedAt"
    hash_key        = "status"
    range_key       = "updatedAt"
    projection_type = "ALL"
  }

  server_side_encryption {
    enabled = true
  }

  point_in_time_recovery {
    enabled = true
  }

  tags = {
    Name        = "${var.table_prefix}-work-orders"
    Description = "OS no Execution - fila do mecanico diagnostico e execucao - ${var.environment}"
  }
}

# Outbox das respostas ao orquestrador. Índice status-createdAt para o relay; TTL apaga as enviadas.
resource "aws_dynamodb_table" "outbox" {
  name         = "${var.table_prefix}-outbox"
  billing_mode = "PAY_PER_REQUEST"
  hash_key     = "messageId"

  attribute {
    name = "messageId"
    type = "S"
  }

  attribute {
    name = "status"
    type = "S"
  }

  attribute {
    name = "createdAt"
    type = "S"
  }

  global_secondary_index {
    name            = "status-createdAt"
    hash_key        = "status"
    range_key       = "createdAt"
    projection_type = "ALL"
  }

  ttl {
    attribute_name = "expiresAt"
    enabled        = true
  }

  server_side_encryption {
    enabled = true
  }

  point_in_time_recovery {
    enabled = true
  }

  tags = {
    Name        = "${var.table_prefix}-outbox"
    Description = "Outbox das respostas da saga - ${var.environment}"
  }
}

# Idempotência do consumo: messageId já processado; TTL apaga depois da retenção.
resource "aws_dynamodb_table" "processed_messages" {
  name         = "${var.table_prefix}-processed-messages"
  billing_mode = "PAY_PER_REQUEST"
  hash_key     = "messageId"

  attribute {
    name = "messageId"
    type = "S"
  }

  ttl {
    attribute_name = "expiresAt"
    enabled        = true
  }

  server_side_encryption {
    enabled = true
  }

  point_in_time_recovery {
    enabled = true
  }

  tags = {
    Name        = "${var.table_prefix}-processed-messages"
    Description = "Mensagens ja processadas - idempotencia - ${var.environment}"
  }
}
