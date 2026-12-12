terraform {
  required_version = ">= 1.5.0"
  required_providers {
    aws = {
      source  = "hashicorp/aws"
      version = "~> 5.0"
    }
  }
}

# Credenciais: as do Learner Lab (variáveis de ambiente no CI ou ~/.aws/credentials localmente).
provider "aws" {
  region = var.aws_region

  default_tags {
    tags = local.common_tags
  }
}
