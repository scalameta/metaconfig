package metaconfig
package annotation

import scala.annotation.StaticAnnotation
import scala.collection.compat.immutable.ArraySeq
import scala.language.implicitConversions

import org.typelevel.paiges.Doc

final case class ShortName(value: Char) extends StaticAnnotation
final case class ExtraName(value: String) extends StaticAnnotation
final case class DeprecatedName(
    name: String,
    message: String,
    sinceVersion: String,
) extends StaticAnnotation {
  override def toString: String =
    s"Setting '$name' is deprecated since version $sinceVersion. $message"
}
final case class ExampleValue(value: String) extends StaticAnnotation
final case class BinaryName(value: String) extends StaticAnnotation
final case class Usage(value: String) extends StaticAnnotation
final case class Description(value: String) extends StaticAnnotation
final case class ExampleUsage(value: String) extends StaticAnnotation
final case class DescriptionDoc(value: Doc) extends StaticAnnotation
final case class SinceVersion(value: String) extends StaticAnnotation
final case class Deprecated(message: String, since: String)
    extends StaticAnnotation
final case class Repeated() extends StaticAnnotation
final case class Inline() extends StaticAnnotation
final case class Dynamic() extends StaticAnnotation
final case class Hidden() extends StaticAnnotation
final case class Flag() extends StaticAnnotation
final case class Section(name: String) extends StaticAnnotation
final case class TabCompleteAsPath() extends StaticAnnotation
final case class CatchInvalidFlags() extends StaticAnnotation
final case class TabCompleteAsOneOf(options: String*) extends StaticAnnotation

/**   - if conv is null, conf value is moved as-is
  *   - if conv returns null, value is not moved at all
  *   - otherwise, old value is removed, and converted is inserted
  */
final class SectionRename(
    oldName: String,
    newName: String,
    conv: Conf => Conf = null,
) extends StaticAnnotation {
  def this(
      oldName: String,
      newName: String,
      conv: PartialFunction[Conf, Conf],
      orElse: Conf => Conf,
  ) = this(oldName, newName, SectionRename.toFunc(conv, orElse))

  /**   - if conv doesn't match, conf value is moved as-is
    *   - if conv returns null, value is not moved at all
    */
  def this(
      oldName: String,
      newName: String,
      conv: PartialFunction[Conf, Conf],
  ) = this(oldName, newName, conv, identity[Conf])

  require(oldName.nonEmpty && newName.nonEmpty)
  val oldNameAsSeq: Seq[String] = ArraySeq.unsafeWrapArray(oldName.split('.'))
  val newNameAsSeq: Seq[String] = ArraySeq.unsafeWrapArray(newName.split('.'))
  override def toString: String =
    s"Section '$oldName' is deprecated and renamed as '$newName'"
  private[metaconfig] def convert(conf: Conf): Conf =
    if (conv eq null) conf else conv(conf)
  private[metaconfig] def convert(conf: Configured[Conf]): Conf = conf match {
    case Configured.Ok(conf) => convert(conf)
    case _ => null
  }
}

object SectionRename {

  private def toFunc(
      conv: PartialFunction[Conf, Conf],
      orElse: Conf => Conf,
  ): Conf => Conf =
    if ((conv eq null) || (conv eq PartialFunction.empty)) orElse
    else conv.applyOrElse(_, orElse)

  def apply(
      oldName: String,
      newName: String,
      conv: Conf => Conf = null,
  ): SectionRename = new SectionRename(oldName, newName, conv)

  def apply(
      oldName: String,
      newName: String,
      conv: PartialFunction[Conf, Conf],
  ): SectionRename = new SectionRename(oldName, newName, conv)

  def apply(
      conv: PartialFunction[Conf, Conf],
  )(oldName: String, newName: String): SectionRename =
    new SectionRename(oldName, newName, conv)

  /** - if conv doesn't match, or returns null, value is not moved at all */
  def partial(
      conv: PartialFunction[Conf, Conf],
  )(oldName: String, newName: String): SectionRename =
    apply(oldName, newName, toFunc(conv, (_: Conf) => null))

  implicit def fromTuple(obj: (String, String)): SectionRename =
    apply(obj._1, obj._2)

  def shared(
      oldName: String,
      newName: String,
      conv: Conf => Conf = null,
  ): SectionRename = new SectionRename(oldName, newName, conv)

  def shared(
      oldName: String,
      newName: String,
      conv: PartialFunction[Conf, Conf],
  ): SectionRename = shared(oldName, newName, toFunc(conv, identity[Conf]))

  def shared(
      conv: PartialFunction[Conf, Conf],
  )(oldName: String, newName: String): SectionRename =
    shared(oldName, newName, conv)
}
