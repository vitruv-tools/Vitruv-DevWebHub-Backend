/**
 * In-process contract of the VSUM core (spec 006 contracts/core-api.md). Only records, ids,
 * strings and collections cross it; no EMF, Vitruv or wrapper types.
 */
@org.springframework.modulith.ApplicationModule(allowedDependencies = "platformcommons :: **")
package tools.vitruv.framework.remote.coreapi;
