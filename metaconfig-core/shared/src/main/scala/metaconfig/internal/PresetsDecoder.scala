package metaconfig.internal

import metaconfig.*

private[metaconfig] class PresetsDecoder[S, A](
    dec: ConfDecoderExT[S, A],
    key: String,
    fconv: PartialFunction[Conf, Conf],
    presetOf: (Option[S], Conf) => Option[S],
) extends ConfDecoderExT[S, A] with Transformable[ConfDecoderExT[S, A]] {

  override def read(state: Option[S], conf: Conf): Configured[A] = conf match {
    case obj: Conf.Obj => obj.removeKey(key) match {
        case Some((value, rest)) => presetOf(state, convertValue(value)) match {
            case Some(preset) => dec.read(Some(preset), Conf.Obj(rest))
            case _ => unsupported(value)
          }
        case _ => dec.read(state, conf)
      }
    case _ => dec.read(state, conf) match {
        case _: Configured.NotOk =>
          if (presetOf(state, convertValue(conf)).isDefined) ConfError
            .message(s"write '$key = ${conf.show}' inside this section")
            .atPos(conf.pos).notOk
          else unsupported(conf)
        case res => res
      }
  }

  override def convert(conf: Conf): Conf = convert(None, conf)
  override def convert(state: Option[S], conf: Conf): Conf = conf match {
    case obj: Conf.Obj => obj.removeKey(key) match {
        case Some((value, rest)) =>
          val converted = convertValue(value)
          val base = presetOf(state, converted).orElse(state)
          dec.convert(base, Conf.Obj(rest)) match {
            case res: Conf.Obj => Conf.Obj((key -> converted) :: res.values)
            case res => res
          }
        case _ => dec.convert(state, conf)
      }
    case _ => dec.convert(state, conf)
  }

  override def transform(f: SelfType => SelfType): SelfType =
    new PresetsDecoder(f(dec), key, fconv, presetOf)

  private def convertValue(value: Conf): Conf = fconv
    .applyOrElse(value, identity[Conf])

  private def unsupported(value: Conf): Configured[A] = ConfError
    .message(s"unsupported preset: $key = ${value.show}").atPos(value.pos).notOk

}
