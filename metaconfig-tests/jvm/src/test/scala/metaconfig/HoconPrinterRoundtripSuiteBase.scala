package metaconfig

import metaconfig.Generators.argConfShow

import org.scalacheck.Prop.forAll

abstract class HoconPrinterRoundtripSuiteBase(implicit
    metaconfigParser: MetaconfigParser,
) extends munit.ScalaCheckSuite {

  import Conf.*

  protected def assertRoundtrip(conf: String): Unit = {
    val a = parseString(conf).get
    val b = parseString(printHocon(a)).get
    assertEquals(a, b)
  }

  protected def ignore(conf: String): Unit = super.test(conf.ignore) {}

  protected def checkRoundtrip(
      conf: String,
      error: Option[String] = None,
  ): Unit = test(conf.take(100))(error match {
    case None => assertRoundtrip(conf)
    case Some(msg) =>
      val printed = printHocon(parseString(conf).get)
      Configured.fromExceptionThrowingFlatten(parseString(printed)) match {
        case Configured.Ok(b) =>
          fail(s"Expected error '$msg' but got $b instead")
        case Configured.NotOk(err) => assert(err.msg.contains(msg))
      }
  })

  property("roundtrip")(forAll((conf: ConfShow) => assertRoundtrip(conf.str)))

  ignore(
    """
      |a.a = "d"
      |a.bc = 9
    """.stripMargin,
  )

  checkRoundtrip(
    """
      |aa.bb = true
      |aa.d = 3
      |aa.aa = "cb"
    """.stripMargin,
  )

  checkRoundtrip(
    """|a."+" = [1]
       |""".stripMargin,
    Some("path has a leading, trailing, or two adjacent period '.'"),
  )

  checkRoundtrip(
    """|a."lang:x" = 1
       |""".stripMargin,
    Some("Expecting end of input or a comma, got '='"),
  )

  checkRoundtrip(
    """|a = "x\\.y"
       |""".stripMargin,
    Some("backslash followed by '.', this is not a valid escape sequence"),
  )

  checkRoundtrip(
    """|a = "x\"y"
       |""".stripMargin,
    Some("End of input but string quote was still open"),
  )
}
