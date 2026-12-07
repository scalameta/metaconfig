package metaconfig

class SConfigImplicitsSuite extends munit.FunSuite {
  private def assertOutcome(errors: String, expected: String)(implicit
      loc: munit.Location,
  ): Unit =
    assertEquals(if (errors.isEmpty) "compiles" else "error", expected, errors)

  test("new import") {
    val errors = compileErrors(
      """
      import metaconfig.Conf
      import metaconfig.SConfigImplicits._
      Conf.parseString("a = 1")
    """,
    )
    assertOutcome(errors, "compiles")
  }

  test("old import") {
    val errors = compileErrors(
      """
      import metaconfig.Conf
      import metaconfig.sconfig._
      Conf.parseString("a = 1")
    """,
    )
    assertOutcome(errors, "compiles")
  }

  test("no import") {
    val errors = compileErrors(
      """
      import metaconfig.Conf
      Conf.parseString("a = 1")
    """,
    )
    assertOutcome(errors, "error")
  }

  test("old member imported by name") {
    val errors = compileErrors(
      """
      import metaconfig.Conf
      import metaconfig.sconfig.sConfigMetaconfigParser
      Conf.parseString("a = 1")
    """,
    )
    assertOutcome(errors, "error")
  }

  test("old member passed explicitly") {
    val errors = compileErrors(
      """
      import metaconfig.Conf
      Conf.parseString("a = 1")(
        metaconfig.sconfig.sConfigMetaconfigParser
      )
    """,
    )
    assertOutcome(errors, "compiles")
  }

  test("new import, then old import") {
    val errors = compileErrors(
      """
      import metaconfig.Conf
      import metaconfig.SConfigImplicits._
      import metaconfig.sconfig._
      val p: SConfigImplicits.sConfigParser.type =
        SConfigImplicitsSuite.picked
    """,
    )
    assertOutcome(errors, "compiles")
  }

  test("old import, then new import") {
    val errors = compileErrors(
      """
      import metaconfig.Conf
      import metaconfig.sconfig._
      import metaconfig.SConfigImplicits._
      val p: SConfigImplicits.sConfigParser.type =
        SConfigImplicitsSuite.picked
    """,
    )
    assertOutcome(errors, "compiles")
  }

  test("old import nested in new import") {
    val errors = compileErrors(
      """
      import metaconfig.Conf
      import metaconfig.SConfigImplicits._
      locally {
        import metaconfig.sconfig._
        val p: SConfigImplicits.sConfigParser.type =
          SConfigImplicitsSuite.picked
      }
    """,
    )
    assertOutcome(errors, "compiles")
  }

  test("new import nested in old import") {
    val errors = compileErrors(
      """
      import metaconfig.Conf
      import metaconfig.sconfig._
      locally {
        import metaconfig.SConfigImplicits._
        val p: SConfigImplicits.sConfigParser.type =
          SConfigImplicitsSuite.picked
      }
    """,
    )
    assertOutcome(errors, "compiles")
  }
}

object SConfigImplicitsSuite {
  def picked(implicit parser: MetaconfigParser): parser.type = parser
}
