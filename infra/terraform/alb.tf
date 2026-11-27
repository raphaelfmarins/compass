# One ALB for both public hosts, TLS with an ACM certificate, DNS on Cloudflare.
# compass.vox-a.ai is proxied (Full strict TLS). auth.compass.vox-a.ai is DNS-only: Cloudflare's free
# Universal SSL covers only one subdomain level, so the edge cannot terminate TLS for it.

data "cloudflare_zone" "main" {
  filter = { name = var.zone_name }
}

resource "aws_security_group" "alb" {
  name        = "${local.name}-alb"
  description = "Public ALB"
  vpc_id      = aws_vpc.main.id
}

resource "aws_vpc_security_group_ingress_rule" "alb" {
  for_each          = toset(["80", "443"])
  security_group_id = aws_security_group.alb.id
  cidr_ipv4         = "0.0.0.0/0"
  ip_protocol       = "tcp"
  from_port         = tonumber(each.key)
  to_port           = tonumber(each.key)
  description       = "Public ${each.key}"
}

resource "aws_vpc_security_group_egress_rule" "alb_to_service" {
  for_each                     = local.public_services
  security_group_id            = aws_security_group.alb.id
  referenced_security_group_id = aws_security_group.service[each.key].id
  ip_protocol                  = "tcp"
  from_port                    = local.services[each.key].port
  to_port                      = local.services[each.key].port
  description                  = "To ${each.key}"
}

resource "aws_lb" "main" {
  name                       = local.name
  load_balancer_type         = "application"
  subnets                    = aws_subnet.public[*].id
  security_groups            = [aws_security_group.alb.id]
  drop_invalid_header_fields = true
}

resource "aws_lb_target_group" "service" {
  for_each             = local.public_services
  name                 = "${local.name}-${each.key}"
  port                 = local.services[each.key].port
  protocol             = "HTTP"
  target_type          = "ip"
  vpc_id               = aws_vpc.main.id
  deregistration_delay = 30

  health_check {
    path                = local.services[each.key].health
    matcher             = "200"
    interval            = 15
    healthy_threshold   = 2
    unhealthy_threshold = 3
  }
}

resource "aws_acm_certificate" "main" {
  domain_name               = var.web_host
  subject_alternative_names = [var.auth_host]
  validation_method         = "DNS"

  lifecycle {
    create_before_destroy = true
  }
}

resource "cloudflare_dns_record" "acm_validation" {
  for_each = { for option in aws_acm_certificate.main.domain_validation_options : option.domain_name => option }
  zone_id  = data.cloudflare_zone.main.zone_id
  name     = trimsuffix(each.value.resource_record_name, ".")
  type     = each.value.resource_record_type
  content  = trimsuffix(each.value.resource_record_value, ".")
  ttl      = 300
  proxied  = false
}

resource "aws_acm_certificate_validation" "main" {
  certificate_arn         = aws_acm_certificate.main.arn
  validation_record_fqdns = [for record in cloudflare_dns_record.acm_validation : record.name]
}

resource "aws_lb_listener" "http" {
  load_balancer_arn = aws_lb.main.arn
  port              = 80
  protocol          = "HTTP"

  default_action {
    type = "redirect"
    redirect {
      port        = "443"
      protocol    = "HTTPS"
      status_code = "HTTP_301"
    }
  }
}

resource "aws_lb_listener" "https" {
  load_balancer_arn = aws_lb.main.arn
  port              = 443
  protocol          = "HTTPS"
  ssl_policy        = "ELBSecurityPolicy-TLS13-1-2-Res-2021-06"
  certificate_arn   = aws_acm_certificate_validation.main.certificate_arn

  default_action {
    type = "fixed-response"
    fixed_response {
      content_type = "text/plain"
      status_code  = "404"
    }
  }
}

resource "aws_lb_listener_rule" "host" {
  for_each     = { web = var.web_host, auth = var.auth_host }
  listener_arn = aws_lb_listener.https.arn
  priority     = each.key == "web" ? 10 : 20

  action {
    type             = "forward"
    target_group_arn = aws_lb_target_group.service[each.key].arn
  }

  condition {
    host_header {
      values = [each.value]
    }
  }
}

resource "cloudflare_dns_record" "web" {
  zone_id = data.cloudflare_zone.main.zone_id
  name    = var.web_host
  type    = "CNAME"
  content = aws_lb.main.dns_name
  ttl     = 1
  proxied = true
}

resource "cloudflare_dns_record" "auth" {
  zone_id = data.cloudflare_zone.main.zone_id
  name    = var.auth_host
  type    = "CNAME"
  content = aws_lb.main.dns_name
  ttl     = 300
  proxied = false
}

# Full (strict) TLS to the origin for the Compass host only; other hosts in the zone keep their mode.
# Cloudflare's Free Managed Ruleset (WAF) is applied to proxied traffic by default on the free plan.
# Needs a token with the zone "Config Rules: Edit" permission (var.cloudflare_strict_tls_rule).
resource "cloudflare_ruleset" "config" {
  count   = var.cloudflare_strict_tls_rule ? 1 : 0
  zone_id = data.cloudflare_zone.main.zone_id
  name    = "compass-config"
  kind    = "zone"
  phase   = "http_config_settings"
  rules = [{
    description       = "Compass: Full (strict) TLS to the origin"
    expression        = "(http.host eq \"${var.web_host}\")"
    action            = "set_config"
    action_parameters = { ssl = "strict" }
    enabled           = true
  }]
}
