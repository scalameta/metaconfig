package metaconfig.internal

import metaconfig.*

private[metaconfig] class OverridesDecoder[S, A](
    dec: ConfDecoderExT[S, A],
    key: String,
)(implicit ev: A <:< S)
    extends ConfDecoderExT[S, A] with Transformable[ConfDecoderExT[S, A]] {

  override def read(state: Option[S], conf: Conf): Configured[A] = dec
    .read(state, conf)

  override def convert(conf: Conf): Conf = convert(None, conf)
  override def convert(state: Option[S], conf: Conf): Conf =
    dec.convert(state, conf) match {
      case res: Conf.Obj => res
          .replaceKeyIfVal(key) { case sections: Conf.Obj =>
            val parent = read(state, conf) match {
              case Configured.Ok(value) => Some(ev(value))
              case _ => state
            }
            sections.mapValues(convert(parent, _))
          }.getOrElse(res)
      case res => res
    }

  override def transform(f: SelfType => SelfType): SelfType =
    new OverridesDecoder(f(dec), key)

}
