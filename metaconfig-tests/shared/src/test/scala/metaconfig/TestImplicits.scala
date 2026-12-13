package metaconfig

object TestImplicits {

  implicit class XtensionTestString(private val self: String) extends AnyVal {
    // a CRLF checkout, as on Windows, puts CRLF into multi-line literals
    def nl2lf: String = self.replace("\r\n", "\n")
  }

}
