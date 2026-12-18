/**
 * In-process contract of identity (spec 006 contracts/identity-api.md). Only records, strings and
 * collections cross it; no JPA entities or repositories.
 */
@org.springframework.modulith.ApplicationModule(allowedDependencies = "platformcommons :: **")
package tools.vitruv.framework.remote.identityapi;
