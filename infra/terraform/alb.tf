# One ALB for both public hosts, TLS with an ACM certificate. Both hosts are proxied by Cloudflare
# (Full strict TLS to the origin) and the ALB accepts traffic from Cloudflare's IP ranges only.

data "cloudflare_zone" "main" {
  filter = { name = var.zone_name }
}

resource "aws_security_group" "alb" {
  name        = "${local.name}-alb"
  description = "Public ALB"
  vpc_id      = aws_vpc.main.id
}

data "cloudflare_ip_ranges" "main" {}

locals {
  cloudflare_ingress = {
    for pair in setproduct(concat(data.cloudflare_ip_ranges.main.ipv4_cidrs, data.cloudflare_ip_ranges.main.ipv6_cidrs), [80, 443]) :
    "${pair[0]}:${pair[1]}" => { cidr = pair[0], port = pair[1] }
  }
}

resource "aws_vpc_security_group_ingress_rule" "alb" {
  for_each          = local.cloudflare_ingress
  security_group_id = aws_security_group.alb.id
  cidr_ipv4         = strcontains(each.value.cidr, ":") ? null : each.value.cidr
  cidr_ipv6         = strcontains(each.value.cidr, ":") ? each.value.cidr : null
  ip_protocol       = "tcp"
  from_port         = each.value.port
  to_port           = each.value.port
  description       = "Cloudflare ${each.value.port}"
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

  # web caches BFF reads in each task's memory and a mutation expires them only in the task that served it, so a
  # browser stays on one web task to read its own writes. auth keeps no state in the task.
  stickiness {
    type            = "lb_cookie"
    enabled         = each.key == "web"
    cookie_duration = 86400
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
  ttl     = 1
  proxied = true
}

# Full (strict) TLS to the origin for the whole zone (vox-a.ai serves only Compass; tunnels are unaffected).
# Cloudflare's Free Managed Ruleset (WAF) is applied to proxied traffic by default on the free plan.
resource "cloudflare_zone_setting" "ssl" {
  zone_id    = data.cloudflare_zone.main.zone_id
  setting_id = "ssl"
  value      = "strict"
}
