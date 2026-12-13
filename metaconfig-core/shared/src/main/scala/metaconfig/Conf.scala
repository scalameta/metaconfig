package metaconfig

import metaconfig.Extractors.*
import metaconfig.generic.{Setting, Settings}
import metaconfig.internal.{CliParser, ConfGet, ConfPatch, HoconPrinter}

import java.io.File

import scala.annotation.tailrec
import scala.collection.mutable.ListBuffer
import scala.language.implicitConversions
import scala.util.Try

sealed abstract class Conf extends Product with Serializable {
  def dynamic: ConfDynamic = ConfDynamic(Configured.Ok(this))
  def pos: Position = Position.None
  final def withPos(pos: Position): Conf = ConfOps.withPos(this, pos)
  final def normalize: Conf = ConfOps.normalize(this)
  final def kind: String = ConfOps.kind(this)
  final def show: String = ConfOps.show(this)
  final def foreach(f: Conf => Unit): Unit = ConfOps.foreach(this)(f)
  @deprecated("No longer supported", "0.7.1")
  final def diff(other: Conf): Option[(Conf, Conf)] = ConfOps.diff(this, other)
  override final def toString: String = show
  def as[T](implicit ev: ConfDecoder[T]): Configured[T] = ev.read(this)
  def getSettingOrElse[T: ConfDecoder](
      setting: Setting,
      default: T,
  ): Configured[T] = ConfGet.getOrElse(this, default, setting.allNames)
  def get[T: ConfDecoder](path: String, extraNames: String*): Configured[T] =
    ConfGet.get(this, path, extraNames*)
  def getOrElse[T: ConfDecoder](path: String, extraNames: String*)(
      default: T,
  ): Configured[T] = ConfGet.getOrElse(this, default, path +: extraNames)

  def getNested[T: ConfDecoder](keys: String*): Configured[T] = ConfGet
    .getNested(this, keys*)
}

object Conf {
  def fromMap(value: Map[String, Conf]): Conf = apply(value)
  def fromList(value: List[Conf]): Conf = apply(value)
  def fromBoolean(value: Boolean): Conf = apply(value)
  def fromInt(value: Int): Conf = apply(value)
  def fromBigDecimal(value: BigDecimal): Conf = apply(value)
  def fromNumberOrString(value: String): Conf = Try(apply(BigDecimal(value)))
    .getOrElse(apply(value))
  def fromString(value: String): Conf = apply(value)

  def apply(value: Map[String, Conf]): Obj = Obj(value.toList)
  def apply(value: List[Conf]): Lst = Lst(value)
  def apply(value: Boolean): Bool = Bool(value)
  def apply(value: Int): Num = Num(value)
  def apply(value: BigDecimal): Num = Num(value)
  def apply(value: String): Str = Str(value)
  def nameOf(value: sourcecode.Text[?]): Str = {
    val src = value.source
    Str(src.substring(src.lastIndexOf('.') + 1))
  }
  def nameOfCond(
      flag: Boolean,
      valueT: => sourcecode.Text[?],
      valueF: => sourcecode.Text[?],
  ): Str = if (flag) nameOf(valueT) else nameOf(valueF)

  def parseCliArgs[T: Settings](args: List[String]): Configured[Conf] =
    CliParser.parseArgs[T](args)
  def parseFile(file: File)(implicit
      parser: MetaconfigParser,
  ): Configured[Conf] = Input.File(file).parse
  def parseString(string: String)(implicit
      parser: MetaconfigParser,
  ): Configured[Conf] = Input.String(string).parse
  def parseString(filename: String, string: String)(implicit
      parser: MetaconfigParser,
  ): Configured[Conf] = Input.VirtualFile(filename, string).parse
  def parseInput(input: Input)(implicit
      parser: MetaconfigParser,
  ): Configured[Conf] = input.parse

  /** Pretty-print this value as a HOCON string. */
  def printHocon[T: ConfEncoder](value: T): String = HoconPrinter.toHocon(value)
    .renderTrim(100)

  /** Produce a minimal Conf that when merged with original yields revised. * */
  def patch(original: Conf, revised: Conf): Conf = ConfPatch
    .compact(original, revised)

  /** Applies the patch configuration on top of original. */
  def applyPatch(original: Conf, patch: Conf): Conf = ConfOps
    .merge(original, patch)

  case class Null() extends Conf
  case class Str(value: String) extends Conf {
    def map(f: String => String): Str = Str(f(value))
  }
  implicit def confStrToStr(conf: Str): String = conf.value
  case class Num(value: BigDecimal) extends Conf {
    def abs: Num = Num(value.abs)
    def unary_- : Num = Num(-value)
    def +(other: BigDecimal): Num = Num(value + other)
    def -(other: BigDecimal): Num = Num(value - other)
    def *(other: BigDecimal): Num = Num(value * other)
    def /(other: BigDecimal): Num = Num(value / other)
    def %(other: BigDecimal): Num = Num(value % other)
    def min(other: BigDecimal): Num = Num(value.min(other))
    def max(other: BigDecimal): Num = Num(value.max(other))
    def map(f: BigDecimal => BigDecimal): Num = Num(f(value))
  }
  case class Bool(value: Boolean) extends Conf {
    def unary_! : Bool = Bool(!value)
    def &&(other: Boolean): Bool = Bool(value && other)
    def ||(other: Boolean): Bool = Bool(value || other)
    def map(f: Boolean => Boolean): Bool = Bool(f(value))
  }
  case class Lst(values: List[Conf]) extends Conf {
    def ::(value: Conf): Lst = Lst(value :: values)
    def :::(other: List[Conf]): Lst = Lst(other ::: values)
    def ++(other: List[Conf]): Lst = Lst(values ::: other)
    def map(f: Conf => Conf): Lst = Lst(values.map(f))
    def flatMap(f: Conf => Iterable[Conf]): Lst = Lst(values.flatMap(f))
  }
  object Lst {
    def apply(values: Conf*): Lst = apply(values)
    def apply(values: Iterable[Conf]): Lst = Lst(values.toList)
    def apply(values: Iterator[Conf]): Lst = Lst(values.toList)
  }
  case class Obj(values: Obj.Elems) extends Conf {
    def ::(value: Obj.Elem): Obj = Obj(value :: values)
    def :::(other: Obj.Elems): Obj = Obj(other ::: values)
    def ++(other: Obj.Elems): Obj = Obj(values ::: other)
    // can't name it `map` as there's a pre-existing field
    def transform(f: Obj.Elem => Obj.Elem): Obj = Obj(values.map(f))
    def flatMap(f: Obj.Elem => Iterable[Obj.Elem]): Obj = Obj(values.flatMap(f))
    def isEmpty: Boolean = values.isEmpty
    override final def equals(obj: scala.Any): Boolean = obj match {
      case o: Conf.Obj => map.equals(o.map) // Ignore key ordering.
      case _ => false
    }
    lazy val map: Map[String, Conf] = values.toMap
    def field(key: String): Option[Conf] = map.get(key)
    def keys: List[String] = values.map(_._1)
    def mapValues(f: Conf => Conf): Obj = transform { case (k, v) => k -> f(v) }
    def getOption[T](path: String, extraNames: String*)(implicit
        ev: ConfDecoder[T],
    ): Configured[Option[T]] = ConfGet
      .getOrOK(this, path +: extraNames, ev.read(_).map(Some.apply), None)
    def replace(f: PartialFunction[Obj.Elem, Obj.Elems]): Obj = replaceIf(f)
      .getOrElse(this)
    def replaceIf(f: PartialFunction[Obj.Elem, Obj.Elems]): Option[Obj] = Obj
      .replaceIf(values)(f)
    def replaceKeyIfVal(key: String)(
        f: PartialFunction[Conf, Conf],
    ): Option[Obj] = Obj.replaceKeyIfVal(values)(key)(f)
    def removeMapIf[A](f: PartialFunction[Obj.Elem, A]): Obj.Remapped[A] = Obj
      .removeMapIf(values)(f)
    def removeIf[A](fk: String => Boolean)(fv: Conf => Boolean): Obj.Removed =
      Obj.removeIf(values)(fk)(fv)
    def removeKeyIf(f: String => Boolean): Obj.Removed = Obj
      .removeKeyIf(values)(f)
    def removeKey(key: String): Obj.RemovedVal = Obj.removeKey(values)(key)
    def removeKeyIfVal(key: String)(
        fv: PartialFunction[Conf, Conf],
    ): Obj.RemovedVal = Obj.removeKeyIfVal(values)(key)(fv)
    def removeKeyIgnoreCase(key: String): Obj.Removed = Obj
      .removeKeyIgnoreCase(values)(key)
  }
  object Obj {
    type Elem = (String, Conf)
    type Elems = List[Elem]
    type Remapped[A] = Option[(A, Elems)]
    type Removed = Remapped[Elem]
    type RemovedVal = Remapped[Conf]

    val empty: Obj = Obj(Nil)
    def isEmpty(conf: Conf): Boolean = conf match {
      case conf: Obj => conf.values.isEmpty
      case _ => false
    }

    def apply(values: Elem*): Obj = apply(values)
    def apply(values: Iterable[Elem]): Obj =
      if (values.isEmpty) empty else Obj(values.toList)
    def apply(values: Iterator[Elem]): Obj =
      if (values.hasNext) Obj(values.toList) else empty

    def replaceIf(values: Elems)(f: PartialFunction[Elem, Elems]): Option[Obj] = {
      val add = new ListBuffer[Elems]
      val old = values.filterNot(f.runWith(add += _))
      if (old eq values) None
      else Some(Obj(if (add.isEmpty) old else ConfOps.merge(add += old)))
    }
    def replaceKeyIfVal(values: Elems)(key: String)(
        fv: PartialFunction[Conf, Conf],
    ): Option[Obj] = removeKeyIfVal(values)(key)(fv).map { case (v, rest) =>
      Obj((key -> v) :: rest)
    }
    def removeMapIf[A](
        values: Elems,
    )(f: PartialFunction[Elem, A]): Remapped[A] = {
      var vOpt = Option.empty[A] // will use last
      val res = values.filterNot(f.runWith(x => vOpt = Some(x)))
      vOpt.map(_ -> res)
    }
    def removeIf(
        values: Elems,
    )(fk: String => Boolean)(fv: Conf => Boolean): Removed =
      removeMapIf(values) { case kv @ (k, v) if fk(k) && fv(v) => kv }
    def removeKeyIf(values: Elems)(fk: String => Boolean): Removed =
      removeMapIf(values) { case kv if fk(kv._1) => kv }
    def removeKey(values: Elems)(key: String): RemovedVal =
      removeMapIf(values) { case (`key`, v) => v }
    def removeKeyIfVal(
        values: Elems,
    )(key: String)(fv: PartialFunction[Conf, Conf]): RemovedVal = {
      object extractor {
        def unapply(conf: Conf): Option[Conf] = fv.lift(conf)
      }
      removeMapIf(values) { case (`key`, extractor(v)) => v }
    }
    def removeKeyIgnoreCase(values: Elems)(key: String): Removed =
      removeKeyIf(values)(key.equalsIgnoreCase)
  }

  def getEx[A](state: A, conf: Conf, path: Seq[String])(implicit
      ev: ConfDecoderEx[A],
  ): Configured[A] = ConfGet.getOrOK(conf, path, ev.read(Some(state), _), state)

  def getSettingEx[A: ConfDecoderEx](
      state: A,
      conf: Conf,
      setting: Setting,
  ): Configured[A] = getEx(state, conf, setting.allNames)

  def convertSettingEx[A](state: A, conf: Conf, setting: Setting)(implicit
      ev: ConfDecoderEx[A],
  ): Conf = renameAlternatives(conf, setting, ev.convert(Some(state), _))

  private def renameAlternatives(
      conf: Conf,
      setting: Setting,
      conv: Conf => Conf,
  ): Conf = conf match {
    case obj: Conf.Obj =>
      val map = setting.allNames.zipWithIndex.toMap
      var minidx = Int.MaxValue
      var value: Conf = null
      val values = obj.values.filter { case (k, v) =>
        val foundIdx = map.get(k)
        foundIdx.foreach { idx =>
          if (idx < minidx) {
            minidx = idx
            value = v
          }
        }
        foundIdx.isEmpty
      }
      Conf.Obj(
        if (value eq null) values else (setting.name -> conv(value)) :: values,
      )
    case _ => conf
  }

  def convert[A](conf: Conf, setting: Setting)(implicit
      ev: ConfDecoder[A],
  ): Conf = renameAlternatives(conf, setting, ev.convert)

  def convertEx[A](conf: Conf, setting: Setting)(implicit
      ev: ConfDecoderEx[A],
  ): Conf = renameAlternatives(conf, setting, ev.convert)

  def convertExT[S, A](conf: Conf, setting: Setting)(implicit
      ev: ConfDecoderExT[S, A],
  ): Conf = renameAlternatives(conf, setting, ev.convert)

  implicit class ConfImplicit(private val conf: Conf) extends AnyVal {

    def getEx[A](state: Option[A])(implicit
        ev: ConfDecoderEx[A],
    ): Configured[A] = ev.read(state, conf)

    def getExT[A, B](state: Option[A])(implicit
        ev: ConfDecoderExT[A, B],
    ): Configured[B] = ev.read(state, conf)

    def getConf(key: String): Configured[Conf] = conf match {
      case obj: Conf.Obj =>
        val vOpt = obj.values.collectFirst { case (`key`, v) => v }
        Configured.opt(vOpt)(ConfError.missingField(obj, key))
      case _ => ConfError.typeMismatch(s"Conf.Obj with key '$key'", conf).notOk
    }

    @tailrec
    final def getNestedConf(keys: String*): Configured[Conf] =
      keys.headOption match {
        case None => Configured.Ok(conf)
        case Some(key) => getConf(key) match {
            case Configured.Ok(v) => v.getNestedConf(keys.tail*)
            case x => x
          }
      }

    def nestedWithin(keys: String*): Conf = keys
      .foldRight(conf) { case (k, res) => Conf.Obj(k -> res) }

  }

}

object ConfOps {
  import Conf.*
  def withPos(conf: Conf, newPos: Position): Conf = conf match {
    case Conf.Obj(value) =>
      // Subtyping case classes is bad, but I'm too lazy and I couldn't find a less
      // verbose way to include positions. The alternative I could think of was
      // to write the custom apply/unapply/toString OR pattern match on
      // `case Obj(value, pos)`, which I don't want to do either.
      new Conf.Obj(value) {
        override def pos: Position = newPos
      }
    case Conf.Lst(value) => new Conf.Lst(value) {
        override def pos: Position = newPos
      }
    case Conf.Str(value) => new Conf.Str(value) {
        override def pos: Position = newPos
      }
    case Conf.Bool(value) => new Conf.Bool(value) {
        override def pos: Position = newPos
      }
    case Conf.Num(value) => new Conf.Num(value) {
        override def pos: Position = newPos
      }
    case Conf.Null() => new Conf.Null() {
        override def pos: Position = newPos
      }
  }

  def diff(a: Conf, b: Conf): Option[(Conf, Conf)] = (a, b) match {
    case (o1 @ Obj(v1), o2 @ Obj(v2)) =>
      if (o1.keys != o2.keys) Some(a -> b)
      else v1.map(_._2).zip(v2.map(_._2)).flatMap { case (a, b) => diff(a, b) }
        .headOption
    case (Lst(l1), Lst(l2)) =>
      if (l1.lengthCompare(l2.length) != 0) Some(a -> b)
      else l1.zip(l1).flatMap { case (c1, c2) => diff(c1, c2) }.headOption
    case (Str(x), Str(y)) => if (x != y) Some(a -> b) else None
    case (Bool(x), Bool(y)) => if (x != y) Some(a -> b) else None
    case (Num(x), Num(y)) => if (x != y) Some(a -> b) else None
    case (Null(), Null()) => None
    case _ => Some(a -> b)
  }

  def sortKeys(c: Conf): Conf = ConfOps
    .fold(c)(obj = x => Conf.Obj(x.values.sortBy(_._1)))

  def foreach(conf: Conf)(f: Conf => Unit): Unit = conf match {
    case Str(_) | Bool(_) | Num(_) | Null() => f(conf)
    case Lst(values) =>
      f(conf)
      values.foreach(x => foreach(x)(f))
    case Obj(values) =>
      f(conf)
      values.foreach(x => foreach(x._2)(f))
  }
  def fold(conf: Conf)(
      str: Str => Str = identity,
      num: Num => Num = identity,
      bool: Bool => Bool = identity,
      lst: Lst => Lst = identity,
      obj: Obj => Obj = identity,
  ): Conf = conf match {
    case x: Str => str(x)
    case x: Bool => bool(x)
    case x: Num => num(x)
    case x: Null => x
    case x: Lst => Lst(lst(x).values.map(y => fold(y)(str, num, bool, lst, obj)))
    case x: Obj => obj(x).mapValues(y => fold(y)(str, num, bool, lst, obj))
  }

  def escape(str: String): String =
    if (str eq null) null
    else str.flatMap {
      case '\\' => "\\\\"
      case '\n' => "\\n"
      case '"' => "\\\""
      case other => other.toString
    }

  // TODO(olafur) use something like Paiges to get pretty output.
  final def show(conf: Conf): String = conf match {
    case Str(v) => "\"%s\"".format(escape(v))
    case Num(v) => v.toString()
    case Bool(v) => v.toString
    case Null() => "null"
    case Lst(vs) => vs.map(show).mkString("[", ", ", "]")
    case Obj(vs) => vs.map { case (a, b) => s""""$a": ${show(b)}""" }
        .mkString("{", ", ", "}")
  }

  final def normalize(conf: Conf): Conf = {
    def expandKeys(conf: Conf): Conf = conf match {
      case x: Conf.Lst => x.map(normalize)
      case x: Conf.Obj => x.transform {
          case (NestedKey(key, rest), value) => key ->
              normalize(Obj(rest -> value))
          case (key, value) => key -> normalize(value)
        }
      case _ => conf
    }
    def mergeKeys(conf: Conf): Conf = conf match {
      case x: Obj => merge(Obj.empty, x)
      case x => x
    }
    sortKeys(mergeKeys(expandKeys(conf)))
  }

  final def merge(groups: Iterable[Obj.Elems]): Obj.Elems = groups.flatten
    .foldLeft(List.empty[Obj.Elem]) {
      case (merged, (key, Obj(Nil))) => Obj.removeKey(merged)(key)
          .fold(merged)(_._2)
      case (merged, elemB @ (key, valB)) => Obj.removeKey(merged)(key)
          .fold(elemB :: merged) { case (valA, filtered) =>
            val x = merge(valA, valB)
            if (Obj.isEmpty(x)) filtered else (key -> x) :: filtered
          }
    }

  final def merge(groups: Obj.Elems*): Obj.Elems = merge(groups)

  final def merge(a: Obj, b: Obj): Obj = Obj(merge(a.values, b.values))

  final def merge(a: Conf, b: Conf): Conf = (a, b) match {
    case (a: Obj, b: Obj) => merge(a, b)
    case (_, _) => b
  }

  final def kind(conf: Conf): String = conf match {
    case Str(_) => "String"
    case Num(_) => "Number"
    case Bool(_) => "Boolean"
    case Lst(_) => "List[T]"
    case Obj(_) => "Map[K, V]"
    case Null() => "Null"
  }
}
