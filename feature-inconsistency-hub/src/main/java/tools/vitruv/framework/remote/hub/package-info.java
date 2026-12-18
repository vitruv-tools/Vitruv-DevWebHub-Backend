/** The Inconsistency Hub: items, context, comments and resolution (spec 006). */
@org.springframework.modulith.ApplicationModule(
    allowedDependencies = {
      "hubapi :: **", "coreapi :: **", "identityapi :: **", "platformcommons :: **"
    })
package tools.vitruv.framework.remote.hub;
