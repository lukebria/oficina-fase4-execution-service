output "commands_queue_url" {
  description = "URL da fila de comandos"
  value       = aws_sqs_queue.commands.id
}

output "commands_dlq_url" {
  description = "URL da DLQ dos comandos"
  value       = aws_sqs_queue.commands_dlq.id
}
