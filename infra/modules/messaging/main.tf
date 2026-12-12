# ==============================================================================
# FILA DE COMANDOS DE UM AMBIENTE (decisão 14: FIFO)
# ==============================================================================
# Nome no formato que o OS Service usa para enviar: oficina-fase4-execution-commands-<env>.fifo. Deduplicação pelo
# MessageDeduplicationId que o OS envia (= messageId). Sem queue policy: o OS está na mesma conta (LabRole).
# ==============================================================================

locals {
  commands_name = "${var.project_name}-execution-commands-${var.environment}"
}

# DLQ: comandos que falharam commands_max_receive_count vezes (ilegíveis ou com erro persistente).
resource "aws_sqs_queue" "commands_dlq" {
  name                        = "${local.commands_name}-dlq.fifo"
  fifo_queue                  = true
  content_based_deduplication = false
  message_retention_seconds   = 1209600
  sqs_managed_sse_enabled     = true

  tags = {
    Name        = "${local.commands_name}-dlq.fifo"
    Description = "DLQ dos comandos do orquestrador para o Execution - ${var.environment}"
  }
}

# Comandos do orquestrador (OS Service). Long polling de 20 s, como o consumidor do app.
resource "aws_sqs_queue" "commands" {
  name                        = "${local.commands_name}.fifo"
  fifo_queue                  = true
  content_based_deduplication = false
  visibility_timeout_seconds  = var.commands_visibility_timeout_seconds
  message_retention_seconds   = 345600
  receive_wait_time_seconds   = 20
  sqs_managed_sse_enabled     = true

  redrive_policy = jsonencode({
    deadLetterTargetArn = aws_sqs_queue.commands_dlq.arn
    maxReceiveCount     = var.commands_max_receive_count
  })

  tags = {
    Name        = "${local.commands_name}.fifo"
    Description = "Comandos do orquestrador da saga para o Execution - ${var.environment}"
  }
}

# A DLQ só aceita mensagens da fila de comandos deste ambiente.
resource "aws_sqs_queue_redrive_allow_policy" "commands_dlq" {
  queue_url = aws_sqs_queue.commands_dlq.id

  redrive_allow_policy = jsonencode({
    redrivePermission = "byQueue"
    sourceQueueArns   = [aws_sqs_queue.commands.arn]
  })
}
