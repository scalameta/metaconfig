package metaconfig
package annotation

import metaconfig.internal.ConfGet

import scala.annotation.{StaticAnnotation, tailrec}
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
  *   - otherwise, old value is removed, unless the rename is shared and a later
  *     rename names the same key, and converted is inserted
  */
final class SectionRename private[metaconfig] (
    oldNames: Seq[String],
    newName: String,
)(
    conv: Conf => Conf,
    sectionConv: (Option[Any], Conf.Obj) => Conf,
    private[metaconfig] val shared: Boolean,
) extends StaticAnnotation {
  def this(oldName: String, newName: String, conv: Conf => Conf = null) =
    this(oldName :: Nil, newName)(conv, null, shared = false)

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

  require(oldNames.nonEmpty && oldNames.forall(_.nonEmpty) && newName.nonEmpty)
  private[metaconfig] val oldNamesAsSeq: List[Seq[String]] = oldNames.toList
    .map(SectionRename.path)
  val oldNameAsSeq: Seq[String] = oldNamesAsSeq.head
  val newNameAsSeq: Seq[String] = SectionRename.path(newName)
  override def toString: String = oldNames match {
    case Seq(oldName) =>
      s"Section '$oldName' is deprecated and renamed as '$newName'"
    case _ => oldNames.mkString("Sections '", "', '", "'") +
        s" are deprecated and renamed as '$newName'"
  }
  private[metaconfig] def convert(conf: Conf): Conf =
    if (conv eq null) conf else conv(conf)

  /** Returns what replaces the old names at the new name, or null to keep
    * `section` as it is.
    */
  private[metaconfig] def convert(state: Option[Any], section: Conf.Obj): Conf =
    if (sectionConv eq null)
      ConfGet.getNestedOrNull(section, oldNameAsSeq) match {
        case null => null
        case conf => convert(conf)
      }
    else if (SectionRename.holdsAny(section, oldNamesAsSeq))
      sectionConv(state, section)
    else null

  /** Returns `section` with `value` at the new name: for a plain rename, the
    * section's own value there takes precedence; for a section conversion,
    * `value` does, unless it is an empty object, which leaves `section` as it
    * is
    */
  private[metaconfig] def addTo(section: Conf, value: Conf): Conf =
    if (sectionConv eq null) ConfOps
      .merge(value.nestedWithin(newNameAsSeq*), section)
    else if (Conf.Obj.isEmpty(value)) section
    else ConfOps.merge(section, value.nestedWithin(newNameAsSeq*))
}

object SectionRename {

  @tailrec
  private def holdsAny(section: Conf, names: List[Seq[String]]): Boolean =
    names match {
      case name :: rest => (ConfGet.getNestedOrNull(section, name) ne null) ||
        holdsAny(section, rest)
      case _ => false
    }

  private def path(name: String): Seq[String] = ArraySeq
    .unsafeWrapArray(name.split('.'))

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

  /** As `apply`, but the old key stays for a later rename that also lists it */
  def shared(
      oldName: String,
      newName: String,
      conv: Conf => Conf = null,
  ): SectionRename =
    new SectionRename(oldName :: Nil, newName)(conv, null, shared = true)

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
