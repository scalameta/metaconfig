package metaconfig.internal

import metaconfig.*

object NoTyposDecoder {

  def apply[A: generic.Settings](dec: ConfDecoder[A]): ConfDecoder[A] =
    dec match {
      case _: Decoder[?] => dec
      case x: Transformable[?] => x.asInstanceOf[Transformable[ConfDecoder[A]]]
          .transform(apply(_))
      case _ => new Decoder[A](dec)
    }

  def apply[S, A: generic.Settings](
      dec: ConfDecoderExT[S, A],
  ): ConfDecoderExT[S, A] = dec match {
    case _: DecoderEx[?, ?] => dec
    case x: Transformable[?] => x.asInstanceOf[Transformable[ConfDecoderExT[S, A]]]
        .transform(apply(_))
    case _ => new DecoderEx[S, A](dec)
  }

  private def checkTypos[A](conf: Conf, otherwise: => Configured[A])(implicit
      ev: generic.Settings[A],
  ): Configured[A] = ConfDecoder
    .readWithPartial("Object") { case Conf.Obj(values) =>
      val names = ev.allNames
      val typos = values
        .collect { case (key, obj) if !names.contains(key) => key -> obj.pos }
      ConfError.invalidFieldsOpt(typos, ev.nonHiddenNames)
        .fold(otherwise)(_.notOk)
    }(conf)

  private class Decoder[A: generic.Settings](dec: ConfDecoder[A])
      extends ConfDecoder[A] {
    override def read(conf: Conf): Configured[A] =
      checkTypos(conf, dec.read(conf))
    override def convert(conf: Conf): Conf = dec.convert(conf)
  }

  private class DecoderEx[-S, A: generic.Settings](dec: ConfDecoderExT[S, A])
      extends ConfDecoderExT[S, A] {
    override def read(state: Option[S], conf: Conf): Configured[A] =
      checkTypos(conf, dec.read(state, conf))
    override def convert(conf: Conf): Conf = convert(None, conf)
    override def convert(state: Option[S], conf: Conf): Conf = dec
      .convert(state, conf)
  }

}
