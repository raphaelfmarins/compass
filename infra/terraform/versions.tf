terraform {
  required_version = "1.17.2"

  required_providers {
    aws           = { source = "hashicorp/aws", version = "6.74.0" }
    cloudflare    = { source = "cloudflare/cloudflare", version = "5.29.0" }
    temporalcloud = { source = "temporalio/temporalcloud", version = "1.13.0" }
    random        = { source = "hashicorp/random", version = "3.9.1" }
    archive       = { source = "hashicorp/archive", version = "2.8.1" }
  }

  backend "s3" {
    bucket       = "compass-tfstate-696457893392"
    key          = "compass/terraform.tfstate"
    region       = "us-east-1"
    encrypt      = true
    use_lockfile = true
  }
}

provider "aws" {
  region = var.region
  default_tags {
    tags = { Project = "compass", ManagedBy = "terraform" }
  }
}

# Token from CLOUDFLARE_API_TOKEN, API key from TEMPORAL_CLOUD_API_KEY (scripts/tf.sh reads both from .env).
provider "cloudflare" {}
provider "temporalcloud" {}
