output "dynamodb_table_prefixes" {
  description = "Prefixo das tabelas por ambiente (DYNAMODB_TABLE_PREFIX do app)"
  value       = { for env, m in module.dynamodb : env => m.table_prefix }
}

output "dynamodb_table_names" {
  description = "Nomes das tabelas por ambiente"
  value       = { for env, m in module.dynamodb : env => m.table_names }
}

output "commands_queue_urls" {
  description = "URL da fila de comandos por ambiente (o app a descobre pelo nome; aqui para conferência)"
  value       = { for env, m in module.messaging : env => m.commands_queue_url }
}

output "commands_dlq_urls" {
  description = "URL da DLQ dos comandos por ambiente (alerta de DLQ do plano 09)"
  value       = { for env, m in module.messaging : env => m.commands_dlq_url }
}
