package metaconfig.internal

import metaconfig.{Conf, ConfEncoder, ConfOps}

import org.typelevel.paiges.Doc
import org.typelevel.paiges.Doc.*

object HoconPrinter {

  def toHocon[T: ConfEncoder](value: T): Doc =
    toHocon(ConfEncoder[T].write(value))

  def toHocon(conf: Conf): Doc = {
    def loop(c: Conf): Doc = c match {
      case Conf.Null() | Conf.Str(null) => text("null")
      case Conf.Num(num) => str(num)
      case Conf.Str(str) => quoteString(str)
      case Conf.Bool(bool) => str(bool)
      case Conf.Lst(Nil) => text("[]")
      case Conf.Lst(lst) =>
        val elems = lst.map {
          case c: Conf.Obj => wrap('{', '}', loop(c))
          case x => loop(x)
        }
        wrap('[', ']', intercalate(line, elems))
      case Conf.Obj(obj) =>
        val elems = obj.sortBy(_._1).map { case (k, v) =>
          text(k) + text(" = ") + loop(v)
        }
        intercalate(line, elems)
    }

    loop(flatten(conf))
  }

  def flatten(c: Conf): Conf = c match {
    case x: Conf.Obj => x.flatMap { case (xkey, xval) =>
        val key = quote(xkey)
        flatten(xval) match {
          case Conf.Obj(elems) => elems.map { case (k, v) => s"$key.$k" -> v }
          case value => (key, value) :: Nil
        }
      }
    case x: Conf.Lst => x.map(flatten)
    case x => x
  }

  /* HOCON forbids these characters unquoted, and `.` separates path elements:
   * https://github.com/lightbend/config/blob/main/HOCON.md#unquoted-strings
   */
  private val forbiddenInKey = "$\"{}[]:=,+#`^?!@*&\\."

  private def isBareKey(key: String): Boolean = key.nonEmpty &&
    !key.contains("//") && key.forall { c =>
      forbiddenInKey.indexOf(c) < 0 && !Character.isWhitespace(c) &&
      !Character.isSpaceChar(c)
    }

  private def quote(key: String): String =
    if (isBareKey(key)) key else "\"" + ConfOps.escape(key) + "\""

  private val quote = char('"')

  // Spec is here:
  // https://github.com/lightbend/config/blob/main/HOCON.md#unquoted-strings
  // but this method is conservative and quotes if the string contains non-letter characters
  private def needsQuote(str: String): Boolean = str.isEmpty ||
    str.startsWith("true") || str.startsWith("false") ||
    str.startsWith("null") || str.exists(!_.isLetter)

  private def quoteString(str: String): Doc =
    if (needsQuote(str)) quote + text(ConfOps.escape(str)) + quote else text(str)

  private def wrap(open: Char, close: Char, doc: Doc): Doc =
    (char(open) + line + doc).nested(2) + line + char(close)

}
