variable "table_prefix" {
  description = "Prefixo das tabelas (oficina-fase4-execution-<env>)"
  type        = string
}

variable "environment" {
  description = "Ambiente (homolog ou prod), usado nas descrições"
  type        = string
}
