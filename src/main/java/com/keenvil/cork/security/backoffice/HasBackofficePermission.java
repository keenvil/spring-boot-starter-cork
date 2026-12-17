package com.keenvil.cork.security.backoffice;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Backoffice permission check of an endpoint (ARQUITECTURA "Perfil ASSISTANT y permisos por módulo").
 *
 * <p>Passes when, in the community of the URL, the session:</p>
 * <ul>
 *   <li>has one of {@link #orRoles()} (guards, residents... keep working as today), or</li>
 *   <li>is ADMIN without the {@code CB_ADMIN_RESTRICTED} mark, or ADMIN and the restriction is not enforced
 *       (by default ADMIN passes without asking community-api, see
 *       {@code keenvil.backoffice-permissions.enforce-admins}), or</li>
 *   <li>is a restricted ADMIN or an ASSISTANT holding one of {@link #value()} (OR), counting implied keys
 *       ({@code _MANAGE} implies {@code _VIEW}, see {@link BackofficePermissionKeys}).</li>
 * </ul>
 *
 * <p>ASSISTANT is always checked. The keys are not read from the JWT (it lasts 7 days): they are asked to
 * community-api and cached 60 seconds. With nothing cached and community-api not answering the request is
 * answered with 503.</p>
 */
@Documented
@Retention(RetentionPolicy.RUNTIME)
@Target({ElementType.METHOD, ElementType.TYPE})
public @interface HasBackofficePermission {

  /** Accepted keys ({@code CB_...}); one is enough. */
  String[] value();

  /** Community roles that pass without a key, as today (for example {@code GUARD}, {@code OWNER}). */
  String[] orRoles() default {};
}
