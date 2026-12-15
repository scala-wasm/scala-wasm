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

package org.scalajs.linker.backend.wasmemitter

import org.scalajs.ir.Names.ClassName
import org.scalajs.ir.OriginalName.NoOriginalName
import org.scalajs.ir.Types._
import org.scalajs.ir.WellKnownNames._

import org.scalajs.linker.backend.webassembly._
import org.scalajs.linker.backend.webassembly.Identitities._
import org.scalajs.linker.backend.webassembly.Instructions._

import VarGen._
import org.scalajs.linker.backend.webassembly.{Types => watpe}
import org.scalajs.linker.backend.webassembly.Types.{FunctionType => Sig}

/** Scala.js-specific Wasm generators that are used across the board. */
object SWasmGen {

  def hasNonDefaultZero(tpe: Type): Boolean = tpe match {
    case StringType | UndefType => true
    case _                      => false
  }

  def genZeroOf(tpe: Type)(implicit ctx: WasmContext): Instr = {
    tpe match {
      case BooleanType | CharType | ByteType | ShortType | IntType =>
        I32Const(0)

      case LongType   => I64Const(0L)
      case FloatType  => F32Const(0.0f)
      case DoubleType => F64Const(0.0)
      case StringType => ctx.stringPool.getEmptyStringInstr()
      case UndefType  => GlobalGet(genGlobalID.undef)

      case ClassType(BoxedStringClass, true, _) if ctx.hasJSInterop =>
        RefNull(Types.HeapType.NoExtern)

      case AnyType | ClassType(_, true, _) | ArrayType(_, true, _) |
          ClosureType(_, _, true) | NullType =>
        RefNull(Types.HeapType.None)

      case NothingType | VoidType | ClassType(_, false, _) | ArrayType(_, false, _) |
          ClosureType(_, _, false) | AnyNotNullType | _:RecordType =>
        throw new AssertionError(s"Unexpected type for field: ${tpe.show()}")
    }
  }

  def genLoadTypeData(fb: FunctionBuilder, typeRef: TypeRef): Unit = typeRef match {
    case typeRef: NonArrayTypeRef  => genLoadNonArrayTypeData(fb, typeRef)
    case typeRef: ArrayTypeRef     => genLoadArrayTypeData(fb, typeRef)
    case typeRef: TransientTypeRef => throw new IllegalArgumentException(typeRef.toString())
  }

  def genLoadNonArrayTypeData(fb: FunctionBuilder, typeRef: NonArrayTypeRef): Unit =
    fb += GlobalGet(genGlobalID.forVTable(typeRef))

  def genLoadArrayTypeData(fb: FunctionBuilder, arrayTypeRef: ArrayTypeRef): Unit = {
    val ArrayTypeRef(base, dimensions) = arrayTypeRef

    base match {
      case ClassRef(ObjectClass) | _:PrimRef =>
        /* We can and must directly load level 1 of the array.
         * Then we load one fewer level of dimensions (possibly none at all).
         */
        fb += GlobalGet(genGlobalID.forArrayVTable(base))
        if (dimensions > 1) {
          fb += I32Const(dimensions - 1)
          fb += Call(genFunctionID.specificArrayTypeData)
        }
      case _ =>
        genLoadNonArrayTypeData(fb, base)
        fb += I32Const(dimensions)
        fb += Call(genFunctionID.specificArrayTypeData)
    }
  }

  def genArrayValue(fb: FunctionBuilder, arrayTypeRef: ArrayTypeRef, length: Int)(
      genElems: => Unit)(
      implicit ctx: WasmContext): Unit = {
    genArrayValueFromUnderlying(fb, arrayTypeRef) {
      // Create the underlying array
      genElems
      fb += ArrayNewFixed(genTypeID.underlyingOf(arrayTypeRef), length)
    }
  }

  def genArrayValueFromUnderlying(fb: FunctionBuilder, arrayTypeRef: ArrayTypeRef)(
      genUnderlying: => Unit)(
      implicit ctx: WasmContext): Unit = {
    genStructNewWithVTable(fb, genTypeID.forArrayClass(arrayTypeRef)) {
      genLoadArrayTypeData(fb, arrayTypeRef) // vtable
    } {
      if (!ctx.hasJSInterop)
        fb += I32Const(0) // idHashCode
      genUnderlying
    }
  }

  def genStructNewWithVTable(fb: FunctionBuilder, structTypeID: TypeID)(
      genVTable: => Unit)(genLoadFields: => Unit)(
      implicit ctx: WasmContext): Unit = {
    if (!ctx.useCustomDescriptors) {
      genVTable
      genLoadFields
      fb += StructNew(structTypeID)
    } else {
      genLoadFields
      genVTable
      fb += StructNewDesc(structTypeID)
    }
  }

  def genStringTest(fb: FunctionBuilder)(implicit ctx: WasmContext): Unit = {
    if (ctx.hasJSInterop) {
      fb += ExternConvertAny
      fb += Call(genFunctionID.stringBuiltins.test)
    } else {
      fb += RefTest(Types.RefType(genTypeID.StringStruct))
    }
  }

  def genStringCast(fb: FunctionBuilder, nullable: Boolean = false)(
      implicit ctx: WasmContext): Unit = {

    if (ctx.hasJSInterop)
      fb += ExternConvertAny
    else
      fb += RefCast(Types.RefType(nullable, genTypeID.StringStruct))
  }

  /** Unbox the `anyref` on the stack to the target `PrimType`.
   *
   *  `targetTpe` must not be `NothingType`, `NullType` nor `VoidType`.
   *
   *  The type left on the stack is non-nullable.
   */
  def genUnbox(fb: FunctionBuilder, targetTpe: PrimType)(implicit ctx: WasmContext): Unit = {
    targetTpe match {
      case UndefType =>
        fb += Drop
        fb += GlobalGet(genGlobalID.undef)

      case StringType =>
        genStringCast(fb, nullable = true)
        val sig = watpe.FunctionType(List(ctx.stringType.toNullable), List(ctx.stringType))
        fb.block(sig) { nonNullLabel =>
          fb += BrOnNonNull(nonNullLabel)
          fb += ctx.stringPool.getEmptyStringInstr()
        }

      case CharType | LongType =>
        // Extract the `value` field (the only field) out of the box class.

        val structTypeID = genTypeID.forClass(PrimTypeToBoxedClass(targetTpe))
        val resultType = TypeTransformer.transformPrimType(targetTpe)

        fb.block(Sig(List(watpe.RefType.anyref), List(resultType))) { doneLabel =>
          fb.block(Sig(List(watpe.RefType.anyref), Nil)) { isNullLabel =>
            fb += BrOnNull(isNullLabel)
            fb += RefCast(watpe.RefType(structTypeID))
            fb += StructGet(structTypeID, genFieldID.boxValue)
            fb += Br(doneLabel)
          }
          fb += genZeroOf(targetTpe)
        }

      case BooleanType if !ctx.hasJSInterop =>
        /* There are exactly 3 possible inputs: bTrue, bFalse, and null.
         * The result of the unboxing is true iff the input eq bTrue.
         * Without JS interop, all values are actually eqref, so we can cast
         * and use ref.eq.
         */
        fb += RefCast(watpe.RefType.eqref)
        fb += GlobalGet(genGlobalID.bTrue)
        fb += RefEq

      case NothingType | NullType | VoidType =>
        throw new IllegalArgumentException(s"Illegal type in genUnbox: $targetTpe")

      case targetTpe: PrimTypeWithRef =>
        fb += Call(genFunctionID.unbox(targetTpe.primRef))
    }
  }

  /** Codegen to box a primitive `char`/`long` into a `CharacterBox`/`LongBox`. */
  def genBoxCharOrLong(fb: FunctionBuilder, primType: watpe.SimpleType, boxClassName: ClassName)(
      implicit ctx: WasmContext): Unit = {
    /* We use a direct `StructNew` instead of the logical call to `newDefault`
     * plus constructor call. We can do this because we know that this is
     * what the constructor would do anyway (so we're basically inlining it).
     */

    if (ctx.useCustomDescriptors && ctx.hasJSInterop) {
      // No need to store the value on the stack; it's the first thing we need on the stack.
      fb += GlobalGet(genGlobalID.forVTable(boxClassName))
      fb += StructNewDesc(genTypeID.forClass(boxClassName))
    } else {
      // Otherwise, either we need the vtable or the idHashCode (or both) before the value.
      val primLocal = fb.addLocal(NoOriginalName, primType)
      fb += LocalSet(primLocal)
      genStructNewWithVTable(fb, genTypeID.forClass(boxClassName)) {
        fb += GlobalGet(genGlobalID.forVTable(boxClassName))
      } {
        if (!ctx.hasJSInterop)
          fb += I32Const(0) // idHashCode
        fb += LocalGet(primLocal)
      }
    }
  }
}
