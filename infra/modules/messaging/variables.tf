variable "project_name" {
  description = "Prefixo dos nomes (oficina-fase4)"
  type        = string
}

variable "environment" {
  description = "Ambiente (homolog ou prod): sufixo dos nomes, igual ao MESSAGING_ENV do app"
  type        = string
}

variable "commands_visibility_timeout_seconds" {
  description = "Tempo até um comando não apagado voltar para a fila"
  type        = number
}

variable "commands_max_receive_count" {
  description = "Recebimentos antes de o comando ir para a DLQ"
  type        = number
}
