/**
 * In-process contract of the Inconsistency Hub for other features (spec 006
 * contracts/inconsistency-hub-api.md). The core never uses it; it reaches the Hub through
 * core-api.
 */
@org.springframework.modulith.ApplicationModule(allowedDependencies = "platformcommons :: **")
package tools.vitruv.framework.remote.hubapi;
