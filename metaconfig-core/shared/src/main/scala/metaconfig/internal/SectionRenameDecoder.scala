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
    .renameSections(renames)(None, conf)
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
    override def read(state: Option[S], conf: Conf): Configured[A] = dec
      .read(state, renameSections(renames)(state, conf))
    override def transform(f: SelfType => SelfType): SelfType =
      apply(f(dec), renames)
    override def convert(conf: Conf): Conf = convert(None, conf)
    override def convert(state: Option[S], conf: Conf): Conf = dec
      .convert(state, renameSections(renames)(state, conf))
  }

  @tailrec
  private def renameSections(
      values: List[annotation.SectionRename],
  )(state: Option[Any], conf: Conf): Conf = values match {
    case head :: rest =>
      renameSections(rest)(state, renameSection(head, rest, state, conf))
    case _ => conf
  }

  private def renameSection(
      head: annotation.SectionRename,
      rest: List[annotation.SectionRename],
      state: Option[Any],
      conf: Conf,
  ): Conf = conf match {
    case obj: Conf.Obj => head.convert(state, obj) match {
        case null => conf
        case conv =>
          // delete the old keys, except a shared key if a later rename lists it
          val kept = head.oldNamesAsSeq.foldLeft[Conf](obj) { (acc, name) =>
            if (
              (ConfGet.getNestedOrNull(acc, name) eq null) ||
              head.shared && rest.exists(_.oldNamesAsSeq.contains(name))
            ) acc
            else ConfOps.merge(acc, Conf.Obj.empty.nestedWithin(name*))
          }
          head.addTo(kept, conv)
      }
    case _ => conf
  }

}
