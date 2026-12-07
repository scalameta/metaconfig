package metaconfig

import org.ekrich.config.ConfigFactory

object SConfigImplicits {
  implicit val sConfigParser: MetaconfigParser = (input: Input) => {
    // even if input is Input.File, let's not read it again and just parse as a string
    // also, for JS, ConfigFactory emulates java.io.File but all methods are unimplemented
    def config = ConfigFactory.parseString(input.text)
    sconfig.SConfig2Class.gimmeSafeConf(config, Some(input))
  }
  implicit val sConfigImplicitsImport: sconfig.SConfigImplicitsImport =
    sconfig.SConfigImplicitsImport.instance
}
