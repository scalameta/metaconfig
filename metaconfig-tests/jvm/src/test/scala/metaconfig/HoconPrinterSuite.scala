package metaconfig

import munit.FunSuite

class HoconPrinterSuite extends FunSuite {

  def check(original: Conf, expected: String)(implicit
      loc: munit.Location,
  ): Unit = check(original.toString(), original, expected)

  def check(name: String, original: Conf, expected: String)(implicit
      loc: munit.Location,
  ): Unit = test(name) {
    val obtained = Conf.printHocon(original)
    assertNoDiff(obtained, expected)
  }

  check(
    Conf.Obj(
      "a" -> Conf.Bool(true),
      "b" -> Conf.Null(),
      "c" -> Conf.Num(1),
      "d" -> Conf.Lst(Conf.Str("2"), Conf.Str("")),
      "e" -> Conf.Obj("f" -> Conf.Num(3)),
      "f.g" -> Conf.Num(2),
    ),
    """|"f.g" = 2
       |a = true
       |b = null
       |c = 1
       |d = [
       |  "2"
       |  ""
       |]
       |e.f = 3
       |""".stripMargin.trim,
  )

  check(
    Conf.Obj("a" -> Conf.Lst(Conf.Str("b.c"))),
    """
      |a = [
      |  "b.c"
      |]
    """.stripMargin.trim,
  )

  check(
    Conf.Obj("a" -> Conf.Obj("b.c" -> Conf.Str("d"))),
    """
      |a."b.c" = d
    """.stripMargin.trim,
  )

  check(
    Conf.Obj("a" -> Conf.Obj("+" -> Conf.Lst(Conf.Num(1)))),
    """|a."+" = [
       |  1
       |]
       |""".stripMargin.trim,
  )

  check(
    Conf.Obj("a" -> Conf.Obj("lang:x" -> Conf.Num(1))),
    """|a."lang:x" = 1
       |""".stripMargin.trim,
  )

  check(Conf.Obj("a" -> Conf.Obj("b-c_d" -> Conf.Num(1))), "a.b-c_d = 1")

  check(
    "string with a backslash",
    Conf.Obj("a" -> Conf.Str("x\\.y")),
    """a = "x\\.y"""",
  )

  check(
    "string with a quote",
    Conf.Obj("a" -> Conf.Str("x\"y")),
    """a = "x\"y"""",
  )

  test("show: string with a quote") {
    val expected = "\"x\\\"y\""
    assertNoDiff(Conf.Str("x\"y").show, expected)
  }

}
