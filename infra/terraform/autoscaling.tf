# Application Auto Scaling: every ECS service tracks 60% average CPU between 1 task and its max_tasks (ecs.tf);
# running = false pins every service at 0. The services ignore desired_count, so an apply never undoes a scale-out.
# CPU only: the JVM heap (api, workers) and the loaded model (embeddings) keep memory flat whether busy or idle.

locals {
  cpu_target = 60

  # A new embeddings task pulls a multi-GB image before it serves (the model itself loads in seconds), so it waits
  # longer before adding another task and keeps the extra capacity longer once a burst of uploads is over.
  scale_out_cooldown = { embeddings = 300 }
  scale_in_cooldown  = { embeddings = 900 }
}

resource "aws_appautoscaling_target" "service" {
  for_each           = local.services
  service_namespace  = "ecs"
  resource_id        = "service/${aws_ecs_cluster.main.name}/${aws_ecs_service.service[each.key].name}"
  scalable_dimension = "ecs:service:DesiredCount"
  min_capacity       = var.running ? 1 : 0
  max_capacity       = var.running ? each.value.max_tasks : 0
}

resource "aws_appautoscaling_policy" "cpu" {
  for_each           = aws_appautoscaling_target.service
  name               = "${local.name}-${each.key}-cpu"
  policy_type        = "TargetTrackingScaling"
  service_namespace  = each.value.service_namespace
  resource_id        = each.value.resource_id
  scalable_dimension = each.value.scalable_dimension

  target_tracking_scaling_policy_configuration {
    target_value       = local.cpu_target
    scale_out_cooldown = lookup(local.scale_out_cooldown, each.key, 60)
    scale_in_cooldown  = lookup(local.scale_in_cooldown, each.key, 300)

    predefined_metric_specification {
      predefined_metric_type = "ECSServiceAverageCPUUtilization"
    }
  }
}
