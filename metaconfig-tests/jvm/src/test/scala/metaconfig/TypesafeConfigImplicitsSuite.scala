package metaconfig

class TypesafeConfigImplicitsSuite extends munit.FunSuite {
  private def assertOutcome(errors: String, expected: String)(implicit
      loc: munit.Location,
  ): Unit =
    assertEquals(if (errors.isEmpty) "compiles" else "error", expected, errors)

  test("new import") {
    val errors = compileErrors(
      """
      import metaconfig.Conf
      import metaconfig.TypesafeConfigImplicits._
      Conf.parseString("a = 1")
    """,
    )
    assertOutcome(errors, "compiles")
  }

  test("old import") {
    val errors = compileErrors(
      """
      import metaconfig.Conf
      import metaconfig.typesafeconfig._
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
      import metaconfig.typesafeconfig.typesafeConfigMetaconfigParser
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
        metaconfig.typesafeconfig.typesafeConfigMetaconfigParser
      )
    """,
    )
    assertOutcome(errors, "compiles")
  }

  test("new import, then old import") {
    val errors = compileErrors(
      """
      import metaconfig.Conf
      import metaconfig.TypesafeConfigImplicits._
      import metaconfig.typesafeconfig._
      val p: TypesafeConfigImplicits.typesafeConfigParser.type =
        TypesafeConfigImplicitsSuite.picked
    """,
    )
    assertOutcome(errors, "compiles")
  }

  test("old import, then new import") {
    val errors = compileErrors(
      """
      import metaconfig.Conf
      import metaconfig.typesafeconfig._
      import metaconfig.TypesafeConfigImplicits._
      val p: TypesafeConfigImplicits.typesafeConfigParser.type =
        TypesafeConfigImplicitsSuite.picked
    """,
    )
    assertOutcome(errors, "compiles")
  }

  test("old import nested in new import") {
    val errors = compileErrors(
      """
      import metaconfig.Conf
      import metaconfig.TypesafeConfigImplicits._
      locally {
        import metaconfig.typesafeconfig._
        val p: TypesafeConfigImplicits.typesafeConfigParser.type =
          TypesafeConfigImplicitsSuite.picked
      }
    """,
    )
    assertOutcome(errors, "compiles")
  }

  test("new import nested in old import") {
    val errors = compileErrors(
      """
      import metaconfig.Conf
      import metaconfig.typesafeconfig._
      locally {
        import metaconfig.TypesafeConfigImplicits._
        val p: TypesafeConfigImplicits.typesafeConfigParser.type =
          TypesafeConfigImplicitsSuite.picked
      }
    """,
    )
    assertOutcome(errors, "compiles")
  }
}

object TypesafeConfigImplicitsSuite {
  def picked(implicit parser: MetaconfigParser): parser.type = parser
}
