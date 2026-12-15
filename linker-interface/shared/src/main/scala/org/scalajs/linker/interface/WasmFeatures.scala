/*
 * Scala.js (https://www.scala-js.org/)
 *
 * Copyright EPFL.
 *
 * Licensed under Apache License 2.0
 * (https://www.apache.org/licenses/LICENSE-2.0).
 *
 * See the NOTICE file distributed with this work for
 * additional information regarding copyright ownership.
 */

package org.scalajs.linker.interface

import Fingerprint.FingerprintBuilder

/** WebAssembly features to use when linking.
 *
 *  The options in `WasmFeatures` specify what features of modern versions of
 *  WebAssembly are used by the Scala.js linker.
 *
 *  TODO: Move WIT and Wasm Component packaging options to a dedicated Wasm
 *  Component configuration once such a configuration exists.
 */
final class WasmFeatures private (
    /* We define `val`s separately below so that we can attach Scaladoc to them
     * (putting Scaladoc comments on constructor param `val`s has no effect).
     */
    _exceptionHandling: Boolean,
    _witDirectory: Option[String],
    _witWorld: Option[String],
    _moduleInitializerExport: Option[WasmComponentModuleInitializerExport],
    _useJSPI: Boolean,
    _useCustomDescriptors: Boolean
) {
  import WasmFeatures._

  private def this() = {
    this(
      _exceptionHandling = true,
      _witDirectory = None,
      _witWorld = None,
      _moduleInitializerExport = None,
      _useJSPI = false,
      _useCustomDescriptors = false
    )
  }

  /** Enables WebAssembly exception handling.
   *
   *  Default: `true`
   */
  val exceptionHandling = _exceptionHandling

  /** WIT directory to use when generating a WebAssembly component.
   *
   *  Default: `None`
   */
  val witDirectory = _witDirectory

  /** WIT world to use when generating a WebAssembly component.
   *
   *  Default: `None`
   */
  val witWorld = _witWorld

  /** Wasm Component export that invokes the module initializers.
   *
   *  Default: `None`
   */
  val moduleInitializerExport = _moduleInitializerExport

  def withExceptionHandling(exceptionHandling: Boolean): WasmFeatures =
    copy(exceptionHandling = exceptionHandling)

  @deprecated("No longer required to tell wit directory to linker", "1.23.0")
  def withWitDirectory(witDirectory: Option[String]): WasmFeatures =
    copy(witDirectory = witDirectory)

  @deprecated("No longer required to tell wit world to linker", "1.23.0")
  def withWitWorld(witWorld: Option[String]): WasmFeatures =
    copy(witWorld = witWorld)

  def withModuleInitializerExport(
      moduleInitializerExport: Option[WasmComponentModuleInitializerExport]): WasmFeatures = {
    copy(moduleInitializerExport = moduleInitializerExport)
  }

  /** Enables JSPI, the JavaScript Promise Integration proposal.
   *
   *  Default: `false`
   *
   *  When `true`, the backend supports usage of `js.async/js.await`.
   *
   *  @see [[https://github.com/WebAssembly/js-promise-integration/blob/main/proposals/js-promise-integration/Overview.md]]
   */
  val useJSPI = _useJSPI

  def withUseJSPI(useJSPI: Boolean): WasmFeatures =
    copy(useJSPI = useJSPI)

  /** EXPERIMENTAL: Emit custom descriptors and JS propotypes for `@JSExport`.
   *
   *  Default: `false`
   *
   *  @see [[https://github.com/WebAssembly/custom-descriptors/blob/main/proposals/custom-descriptors/Overview.md]]
   */
  def experimentalUseCustomDescriptors: Boolean = _useCustomDescriptors // def while experimental

  def withExperimentalUseCustomDescriptors(useCustomDescriptors: Boolean): WasmFeatures =
    copy(useCustomDescriptors = useCustomDescriptors)

  override def equals(that: Any): Boolean = that match {
    case that: WasmFeatures =>
      this.exceptionHandling == that.exceptionHandling &&
      this.witDirectory == that.witDirectory &&
      this.witWorld == that.witWorld &&
      this.moduleInitializerExport == that.moduleInitializerExport &&
      this.useJSPI == that.useJSPI &&
      this.experimentalUseCustomDescriptors == that.experimentalUseCustomDescriptors
    case _ =>
      false
  }

  override def hashCode(): Int = {
    import scala.util.hashing.MurmurHash3._
    var acc = HashSeed
    acc = mix(acc, exceptionHandling.##)
    acc = mix(acc, witDirectory.##)
    acc = mix(acc, witWorld.##)
    acc = mix(acc, moduleInitializerExport.##)
    acc = mix(acc, useJSPI.##)
    acc = mixLast(acc, experimentalUseCustomDescriptors.##)
    finalizeHash(acc, 6)
  }

  override def toString(): String = {
    s"""WasmFeatures(
       |  exceptionHandling = $exceptionHandling,
       |  witDirectory = $witDirectory,
       |  witWorld = $witWorld,
       |  moduleInitializerExport = $moduleInitializerExport,
       |  useJSPI = $useJSPI,
       |  experimentalUseCustomDescriptors = $experimentalUseCustomDescriptors
       |)""".stripMargin
  }

  private def copy(
      exceptionHandling: Boolean = this.exceptionHandling,
      witDirectory: Option[String] = this.witDirectory,
      witWorld: Option[String] = this.witWorld,
      moduleInitializerExport: Option[WasmComponentModuleInitializerExport] =
        this.moduleInitializerExport,
      useJSPI: Boolean = this.useJSPI,
      useCustomDescriptors: Boolean = this.experimentalUseCustomDescriptors
  ): WasmFeatures = {
    new WasmFeatures(
      _exceptionHandling = exceptionHandling,
      _witDirectory = witDirectory,
      _witWorld = witWorld,
      _moduleInitializerExport = moduleInitializerExport,
      _useJSPI = useJSPI,
      _useCustomDescriptors = useCustomDescriptors
    )
  }
}

object WasmFeatures {
  private val HashSeed =
    scala.util.hashing.MurmurHash3.stringHash(classOf[WasmFeatures].getName)

  /** Default configuration of Wasm features.
   *
   *  - `exceptionHandling`: true
   *  - `witDirectory`: `None`
   *  - `witWorld`: `None`
   *  - `moduleInitializerExport`: `None`
   *  - `useJSPI`: false
   *  - `experimentalUseCustomDescriptors`: false
   */
  val Defaults: WasmFeatures = new WasmFeatures()

  private[interface] implicit object WasmFeaturesFingerprint extends Fingerprint[WasmFeatures] {

    override def fingerprint(wasmFeatures: WasmFeatures): String = {
      new FingerprintBuilder("WasmFeatures")
        .addField("exceptionHandling", wasmFeatures.exceptionHandling)
        .addField("witDirectory", wasmFeatures.witDirectory)
        .addField("witWorld", wasmFeatures.witWorld)
        .addField("moduleInitializerExport", wasmFeatures.moduleInitializerExport)
        .addField("useJSPI", wasmFeatures.useJSPI)
        .addField("experimentalUseCustomDescriptors", wasmFeatures.experimentalUseCustomDescriptors)
        .build()
    }
  }
}
