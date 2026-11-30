# CloudWatch alarms to the tech team by email (SNS) until the self-hosted Grafana stack takes over alerting.
# Each alarm notifies when it fires and when it clears. The address is var.alert_email (never in code); while it is
# empty the topic has no subscriber, so the alarms change state in CloudWatch but nothing is delivered.

resource "aws_sns_topic" "alerts" {
  name = "${local.name}-alerts"
}

resource "aws_sns_topic_subscription" "alert_email" {
  count     = var.alert_email == "" ? 0 : 1
  topic_arn = aws_sns_topic.alerts.arn
  protocol  = "email"
  endpoint  = var.alert_email
}

locals {
  alarm_actions      = [aws_sns_topic.alerts.arn]
  error_log_services = toset(["api", "workers"])
}

# Scaling cannot absorb more load: the service ran at its maximum task count for 15 minutes.
resource "aws_cloudwatch_metric_alarm" "at_max_capacity" {
  for_each            = local.services
  alarm_name          = "${local.name}-${each.key}-at-max-capacity"
  alarm_description   = "${each.key} has run at its maximum of ${each.value.max_tasks} tasks for 15 minutes."
  namespace           = "AWS/ECS"
  metric_name         = "LiveTaskCount"
  dimensions          = { ClusterName = aws_ecs_cluster.main.name, ServiceName = each.key }
  statistic           = "Minimum"
  period              = 300
  evaluation_periods  = 3
  comparison_operator = "GreaterThanOrEqualToThreshold"
  threshold           = each.value.max_tasks
  treat_missing_data  = "notBreaching"
  alarm_actions       = local.alarm_actions
  ok_actions          = local.alarm_actions
}

resource "aws_cloudwatch_metric_alarm" "embeddings_cpu" {
  alarm_name          = "${local.name}-embeddings-cpu-high"
  alarm_description   = "embeddings average CPU above 90% for 10 minutes."
  namespace           = "AWS/ECS"
  metric_name         = "CPUUtilization"
  dimensions          = { ClusterName = aws_ecs_cluster.main.name, ServiceName = "embeddings" }
  statistic           = "Average"
  period              = 60
  evaluation_periods  = 10
  comparison_operator = "GreaterThanThreshold"
  threshold           = 90
  treat_missing_data  = "notBreaching"
  alarm_actions       = local.alarm_actions
  ok_actions          = local.alarm_actions
}

# 5xx answered by the ALB itself (no healthy target, timeouts) or by web and auth.
resource "aws_cloudwatch_metric_alarm" "alb_5xx" {
  alarm_name          = "${local.name}-alb-5xx"
  alarm_description   = "At least 5 HTTP 5xx responses on the ALB in 5 minutes (ALB and targets)."
  evaluation_periods  = 1
  comparison_operator = "GreaterThanOrEqualToThreshold"
  threshold           = 5
  treat_missing_data  = "notBreaching"
  alarm_actions       = local.alarm_actions
  ok_actions          = local.alarm_actions

  metric_query {
    id          = "total"
    expression  = "FILL(elb, 0) + FILL(target, 0)"
    label       = "5xx responses"
    return_data = true
  }

  dynamic "metric_query" {
    for_each = { elb = "HTTPCode_ELB_5XX_Count", target = "HTTPCode_Target_5XX_Count" }
    content {
      id = metric_query.key
      metric {
        namespace   = "AWS/ApplicationELB"
        metric_name = metric_query.value
        dimensions  = { LoadBalancer = aws_lb.main.arn_suffix }
        stat        = "Sum"
        period      = 300
      }
    }
  }
}

# Spring Boot logs the level as a plain word ("... ERROR 1 --- [compass-api] ..."), so any ERROR line counts.
resource "aws_cloudwatch_log_metric_filter" "errors" {
  for_each       = local.error_log_services
  name           = "${local.name}-${each.key}-errors"
  log_group_name = aws_cloudwatch_log_group.service[each.key].name
  pattern        = "\"ERROR\""

  metric_transformation {
    namespace = "Compass"
    name      = "${each.key}-error-logs"
    value     = "1"
    unit      = "Count"
  }
}

resource "aws_cloudwatch_metric_alarm" "error_logs" {
  for_each            = local.error_log_services
  alarm_name          = "${local.name}-${each.key}-error-logs"
  alarm_description   = "${each.key} logged ERROR events in the last 5 minutes (CloudWatch Logs ${aws_cloudwatch_log_group.service[each.key].name})."
  namespace           = "Compass"
  metric_name         = aws_cloudwatch_log_metric_filter.errors[each.key].metric_transformation[0].name
  statistic           = "Sum"
  period              = 300
  evaluation_periods  = 1
  comparison_operator = "GreaterThanOrEqualToThreshold"
  threshold           = 1
  treat_missing_data  = "notBreaching"
  alarm_actions       = local.alarm_actions
  ok_actions          = local.alarm_actions
}
