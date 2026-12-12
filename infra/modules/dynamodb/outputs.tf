output "table_prefix" {
  description = "Prefixo das tabelas"
  value       = var.table_prefix
}

output "table_names" {
  description = "Nomes das 4 tabelas"
  value = [
    aws_dynamodb_table.catalog.name,
    aws_dynamodb_table.work_orders.name,
    aws_dynamodb_table.outbox.name,
    aws_dynamodb_table.processed_messages.name,
  ]
}
