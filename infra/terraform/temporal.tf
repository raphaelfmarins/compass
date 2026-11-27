# Temporal Cloud namespace with API key auth, and a service account limited to it for the api and workers.
# The provider authenticates with the owner's TEMPORAL_CLOUD_API_KEY; services never receive that key.

resource "temporalcloud_namespace" "compass" {
  name           = local.name
  regions        = ["aws-${var.region}"]
  api_key_auth   = true
  retention_days = 7
}

resource "temporalcloud_service_account" "compass" {
  name = "${local.name}-services"
  namespace_scoped_access = {
    namespace_id = temporalcloud_namespace.compass.id
    permission   = "write"
  }
}

resource "temporalcloud_apikey" "compass" {
  display_name = "${local.name}-services"
  owner_type   = "service-account"
  owner_id     = temporalcloud_service_account.compass.id
  expiry_time  = "2027-11-27T00:00:00Z"
}
