variable "aws_region" {
  description = "Região AWS"
  type        = string
  default     = "us-east-1"
}

variable "project_name" {
  description = "Prefixo dos recursos da Fase 4 (os nomes precisam bater com o que o app monta)"
  type        = string
  default     = "oficina-fase4"
}

variable "service_name" {
  description = "Nome do microsserviço"
  type        = string
  default     = "execution-service"
}

variable "environments" {
  description = "Ambientes (namespaces do K8s). Cada um ganha as 4 tabelas DynamoDB e a fila de comandos com DLQ"
  type        = list(string)
  default     = ["homolog", "prod"]
}

variable "commands_visibility_timeout_seconds" {
  description = "Tempo até um comando não apagado voltar para a fila"
  type        = number
  default     = 60
}

variable "commands_max_receive_count" {
  description = "Recebimentos de um comando antes de ele ir para a DLQ"
  type        = number
  default     = 5
}
