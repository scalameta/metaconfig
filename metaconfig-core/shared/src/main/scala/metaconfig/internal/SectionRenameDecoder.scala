package metaconfig.internal

import metaconfig.*
import metaconfig.generic.Settings

import scala.annotation.tailrec

trait SectionRenameDecoder[A] extends Transformable[A] { self: A =>
  protected val renames: List[annotation.SectionRename]
  protected final def renameSectionsAnd[B](
      conf: Conf,
      func: Conf => Configured[B],
  ): Configured[B] = func(renameSections(conf))
  protected final def convertWith(conf: Conf, dec: ConfConverter): Conf = dec
    .convert(renameSections(conf))
  private def renameSections(conf: Conf): Conf = SectionRenameDecoder
    .renameSections(renames)(conf)
}

object SectionRenameDecoder {

  @tailrec
  def apply[A](
      dec: ConfDecoder[A],
      renames: List[annotation.SectionRename],
  ): ConfDecoder[A] = dec match {
    case x: Decoder[?] =>
      if (x.renames eq renames) dec else apply(x.dec, x.renames ++ renames)
    case _ => new Decoder[A](dec, renames.distinct)
  }

  @tailrec
  def apply[S, A](
      dec: ConfDecoderExT[S, A],
      renames: List[annotation.SectionRename],
  ): ConfDecoderExT[S, A] = dec match {
    case x: DecoderEx[?, ?] =>
      if (x.renames eq renames) dec
      else apply(x.asInstanceOf[DecoderEx[S, A]].dec, x.renames ++ renames)
    case _ => new DecoderEx[S, A](dec, renames.distinct)
  }

  def apply[A](dec: ConfDecoder[A])(implicit ev: Settings[A]): ConfDecoder[A] =
    fromSettings(ev, dec)(apply[A])

  def apply[S, A](dec: ConfDecoderExT[S, A])(implicit
      ev: Settings[A],
  ): ConfDecoderExT[S, A] = fromSettings(ev, dec)(apply[S, A])

  private def fromSettings[D](ev: Settings[?], obj: D)(
      f: (D, List[annotation.SectionRename]) => D,
  ): D = {
    val list = ev.annotations.collect { case x: annotation.SectionRename => x }
    if (list.isEmpty) obj else f(obj, list)
  }

  private class Decoder[A](
      val dec: ConfDecoder[A],
      val renames: List[annotation.SectionRename],
  ) extends ConfDecoder[A] with SectionRenameDecoder[ConfDecoder[A]] {
    override def read(conf: Conf): Configured[A] =
      renameSectionsAnd(conf, dec.read)
    override def transform(f: SelfType => SelfType): SelfType =
      apply(f(dec), renames)
    override def convert(conf: Conf): Conf = convertWith(conf, dec)
  }

  private class DecoderEx[S, A](
      val dec: ConfDecoderExT[S, A],
      val renames: List[annotation.SectionRename],
  ) extends ConfDecoderExT[S, A] with SectionRenameDecoder[ConfDecoderExT[S, A]] {
    override def read(state: Option[S], conf: Conf): Configured[A] =
      renameSectionsAnd(conf, dec.read(state, _))
    override def transform(f: SelfType => SelfType): SelfType =
      apply(f(dec), renames)
    override def convert(conf: Conf): Conf = convert(None, conf)
    override def convert(state: Option[S], conf: Conf): Conf = dec
      .convert(state, renameSections(renames)(conf))
  }

  @tailrec
  private def renameSections(
      values: List[annotation.SectionRename],
  )(conf: Conf): Conf = values match {
    case head :: rest =>
      val oldName = head.oldNameAsSeq
      val merged = head.convert(conf.getNestedConf(oldName*)) match {
        case null => conf
        case conv =>
          val del = Conf.Obj.empty.nestedWithin(oldName*)
          val add = conv.nestedWithin(head.newNameAsSeq*)
          // remove on right (takes precedence), append on left (doesn't)
          ConfOps.merge(add, ConfOps.merge(conf, del))
      }
      renameSections(rest)(merged)
    case _ => conf
  }

}
