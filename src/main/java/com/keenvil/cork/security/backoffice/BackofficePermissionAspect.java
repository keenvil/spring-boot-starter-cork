package com.keenvil.cork.security.backoffice;

import com.keenvil.cork.CommunityIdentifierResolver;
import com.keenvil.cork.error.KeenvilApiException;
import com.keenvil.cork.jwt.JwtUser;
import io.micrometer.core.instrument.MeterRegistry;
import java.lang.reflect.Method;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.reflect.MethodSignature;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

/** Applies {@link HasBackofficePermission} on methods and classes (the method wins). */
@Aspect
public class BackofficePermissionAspect {

  private static final Logger log = LoggerFactory.getLogger(BackofficePermissionAspect.class);
  static final String METRIC = "keenvil.backoffice.permission";

  private final BackofficePermissionService service;
  private final CommunityIdentifierResolver communityResolver;
  private final ObjectProvider<MeterRegistry> meters;

  public BackofficePermissionAspect(final BackofficePermissionService service,
      final CommunityIdentifierResolver communityResolver, final ObjectProvider<MeterRegistry> meters) {
    this.service = service;
    this.communityResolver = communityResolver;
    this.meters = meters;
  }

  @Around("@annotation(com.keenvil.cork.security.backoffice.HasBackofficePermission)"
      + " || @within(com.keenvil.cork.security.backoffice.HasBackofficePermission)")
  public Object check(final ProceedingJoinPoint joinPoint) throws Throwable {
    HasBackofficePermission annotation = annotationOf(joinPoint);
    if (annotation == null) {
      return joinPoint.proceed();
    }
    JwtUser user = currentUser();
    if (user == null) {
      throw new KeenvilApiException.Authorization("A session is required.");
    }
    String community = communityResolver.resolve();
    BackofficePermissionService.Decision decision =
        service.decide(user, community, annotation.value(), annotation.orRoles());
    count(decision);
    if (!decision.allowed()) {
      log.warn("Account [{}] without backoffice permission {} in community [{}]: {} ({})",
          user.getUserAccountId(), String.join("|", annotation.value()), community,
          joinPoint.getSignature().toShortString(), decision.reason());
      throw new KeenvilApiException.Forbidden("Missing backoffice permission.", "missingPermission");
    }
    return joinPoint.proceed();
  }

  static HasBackofficePermission annotationOf(final ProceedingJoinPoint joinPoint) {
    Method method = ((MethodSignature) joinPoint.getSignature()).getMethod();
    HasBackofficePermission onMethod = AnnotatedElementUtils.findMergedAnnotation(method,
        HasBackofficePermission.class);
    if (onMethod != null) {
      return onMethod;
    }
    Class<?> target = joinPoint.getTarget() != null ? joinPoint.getTarget().getClass()
        : method.getDeclaringClass();
    return AnnotatedElementUtils.findMergedAnnotation(target, HasBackofficePermission.class);
  }

  private static JwtUser currentUser() {
    Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
    if (authentication != null && authentication.getPrincipal() instanceof JwtUser user) {
      return user;
    }
    return null;
  }

  private void count(final BackofficePermissionService.Decision decision) {
    MeterRegistry registry = meters.getIfAvailable();
    if (registry != null) {
      registry.counter(METRIC, "result", decision.allowed() ? "allowed" : "denied",
          "reason", decision.reason()).increment();
    }
  }
}
