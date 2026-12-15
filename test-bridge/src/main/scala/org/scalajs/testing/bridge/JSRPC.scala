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

package org.scalajs.testing.bridge

import scala.scalajs.js
import scala.scalajs.js.annotation._
import scala.scalajs.LinkingInfo.{linkTimeIf, moduleKind}
import scala.scalajs.LinkingInfo.ModuleKind.WasmComponent

import scala.concurrent.duration._

import org.scalajs.testing.common.RPCCore

/** JS RPC Core. */
private[bridge] final object JSRPC extends RPCCore {
  linkTimeIf(moduleKind == WasmComponent) {
    TestRpcTransport.init()
  } {
    Com.init(handleMessage _)
  }

  def startPollingIfWasmComponent(): Unit = {
    linkTimeIf(moduleKind == WasmComponent) {
      var continue = true
      while (continue) {
        val maybeMsg = TestRpcTransport.poll()
        if (maybeMsg.isDefined) {
          handleMessage(maybeMsg.get)
        } else {
          continue = false
        }
      }
    } {
      () // do nothing
    }
  }

  override protected def send(msg: String): Unit = {
    linkTimeIf(moduleKind == WasmComponent) {
      TestRpcTransport.send(msg)
    } {
      Com.send(msg)
    }
  }

  @js.native
  @JSGlobal("scalajsCom")
  private object Com extends js.Object {
    def init(onReceive: js.Function1[String, Unit]): Unit = js.native
    def send(msg: String): Unit = js.native
    // We support close, but do not use it. The JS side just terminates.
    // def close(): Unit = js.native
  }
}
