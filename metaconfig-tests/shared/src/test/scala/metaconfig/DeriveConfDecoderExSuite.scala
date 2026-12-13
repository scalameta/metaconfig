package metaconfig

import metaconfig.Conf.*

class DeriveConfDecoderExSuite extends munit.FunSuite {

  def checkError(name: String, obj: Conf, expected: String)(implicit
      loc: munit.Location,
  ): Unit = test(name) {
    ConfDecoderEx[AllTheAnnotations].read(None, obj) match {
      case Configured.NotOk(obtained) =>
        assertNoDiff(obtained.toString, expected)
      case Configured.Ok(obtained) => fail(s"Expected error, obtained=$obtained")
    }
  }

  def checkOk(name: String, obj: Conf, expected: AllTheAnnotations): Unit =
    test(name)(checkOk(obj, expected))

  def checkOk[A](cfg: Conf, out: A, in: A = null)(implicit
      loc: munit.Location,
      decoder: ConfDecoderEx[A],
  ): Unit = decoder.read(Option(in), cfg) match {
    case Configured.NotOk(err) => fail(err.toString)
    case Configured.Ok(obtained) => assertEquals[Any, Any](obtained, out)
  }

  private val number = "number" -> Num(42)
  private val string = "string" -> Str("42")

  checkError(
    "typo",
    Obj(number, "sttring" -> Str("42")),
    """|found option 'sttring' which wasn't expected, or isn't valid in this context.
       |	Did you mean 'string'?
       |""".stripMargin,
  )

  checkError(
    "typo2",
    Obj(string, "nummbber" -> Str("42")),
    """|found option 'nummbber' which wasn't expected, or isn't valid in this context.
       |	Did you mean 'number'?
       |""".stripMargin,
  )

  checkOk(
    "basic",
    Obj(
      "number" -> Num(42),
      "string" -> Str("42"),
      "lst" -> Lst(Str("43") :: Nil),
    ),
    AllTheAnnotations(42, "42", List("43")),
  )

  checkOk(
    "extraName",
    Obj("extraName" -> Num(33)),
    AllTheAnnotations(33, "string", List()),
  )

  checkOk(
    "extraName2",
    Obj("extraName2" -> Num(33)),
    AllTheAnnotations(33, "string", List()),
  )

  checkOk(
    "deprecatedName",
    Obj("deprecatedName" -> Num(33)),
    AllTheAnnotations(33, "string", List()),
  )

  checkOk(
    "deprecatedName2",
    Obj("deprecatedName2" -> Num(33)),
    AllTheAnnotations(33, "string", List()),
  )

  test("iterable") {
    val obtained = IsIterable.decoderEx
      .read(None, Obj("b" -> Conf.Lst(Conf.Str("33")))).get
    assert(obtained == IsIterable(b = Iterable("33")))
  }

  test("one param") {
    val obtained = OneParam.decoderEx
      .read(Some(OneParam(42)), Obj("param" -> Num(2))).get
    val expected = OneParam(2)
    assert(obtained == expected)
  }

  test("no param") {
    val decoder = generic.deriveDecoderEx[NoParam](NoParam())
    val obtained = decoder.read(None, Obj("param" -> Num(2))).get
    val expected = NoParam()
    assert(obtained == expected)
  }

  test("either") {
    implicit val decoderOneParam: ConfDecoderEx[OneParam] = generic
      .deriveDecoderEx[OneParam](OneParam()).noTypos
    implicit val decoderHasOption: ConfDecoderEx[HasOption] = generic
      .deriveDecoderEx[HasOption](HasOption()).noTypos
    val either = implicitly[ConfDecoderEx[Either[OneParam, HasOption]]]
    assertEquals(either.read(None, Obj("param" -> Num(2))).get, Left(OneParam(2)))
    assertEquals(
      either.read(Some(Left(OneParam(1))), Obj("param" -> Num(2))).get,
      Left(OneParam(2)),
    )
    assertEquals(
      either.read(Some(Right(HasOption())), Obj("param" -> Num(2))).get,
      Left(OneParam(2)),
    )

    assertEquals(
      either.read(None, Obj("b" -> Num(2))).get,
      Right(HasOption(Some(2))),
    )
    assertEquals(
      either.read(Some(Left(OneParam(1))), Obj("b" -> Num(2))).get,
      Right(HasOption(Some(2))),
    )
    assertEquals(
      either.read(Some(Right(HasOption())), Obj("b" -> Num(2))).get,
      Right(HasOption(Some(2))),
    )

    def getMsg(c: Configured[?]) = c.getError.msg

    assertEquals(
      getMsg(either.read(None, Obj("c" -> Num(3)))),
      "found option 'c' which wasn't expected, or isn't valid in this context.",
    )
    assertEquals(
      getMsg(either.read(Some(Left(OneParam(1))), Obj("c" -> Num(3)))),
      "found option 'c' which wasn't expected, or isn't valid in this context.",
    )
    assertEquals(
      getMsg(either.read(Some(Right(HasOption())), Obj("c" -> Num(3)))),
      "found option 'c' which wasn't expected, or isn't valid in this context.",
    )
  }

  case class MissingSurface(b: Int)

  def checkOption(conf: Conf, expected: HasOption, state: HasOption = HasOption())(
      implicit decoder: ConfDecoderEx[HasOption],
  ): Unit = test("option-" + conf.toString) {
    val obtained = decoder.read(Some(state), conf).get
    assert(obtained == expected)
  }
  checkOption(Obj("b" -> Num(2)), HasOption(Some(2)))
  checkOption(Obj("a" -> Num(2)), HasOption(None))
  checkOption(Obj("b" -> Null()), HasOption(None), HasOption(Some(2)))

  test("section renames from an annotation") {
    val dec = generic.deriveDecoderEx(DeriveConfDecoderExSuite.Renamed())
      .detectSectionRenames
    checkOk(Obj("x" -> Num(2)), DeriveConfDecoderExSuite.Renamed(2))(
      implicitly,
      dec,
    )
  }

  // a decoder whose `convert` shows the state that it receives
  private def stateEcho[S, A]: ConfDecoderExT[S, A] = new ConfDecoderExT[S, A] {
    def read(state: Option[S], conf: Conf): Configured[A] = Configured
      .error("stateEcho")
    override def convert(conf: Conf): Conf = convert(None, conf)
    override def convert(state: Option[S], conf: Conf): Conf =
      Lst(conf, state.fold[Conf](Null())(x => Str(x.toString)))
  }

  def checkConvert[S](
      name: String,
      dec: ConfDecoderExT[S, ?],
      conf: Conf,
      state: S,
  )(withState: Conf, withoutState: Conf)(implicit loc: munit.Location): Unit =
    test(s"convert with state: $name") {
      assertEquals(dec.convert(Some(state), conf), withState)
      assertEquals(dec.convert(None, conf), withoutState)
      assertEquals(dec.convert(conf), withoutState)
    }

  private val c = Str("c")

  checkConvert("contramap", stateEcho[Int, Int].contramap(identity), c, 1)(
    Lst(c, Str("1")),
    Lst(c, Null()),
  )

  checkConvert("map", stateEcho[Int, Int].map(identity), c, 1)(
    Lst(c, Str("1")),
    Lst(c, Null()),
  )

  checkConvert("flatMap", stateEcho[Int, Int].flatMap(Configured.ok), c, 1)(
    Lst(c, Str("1")),
    Lst(c, Null()),
  )

  checkConvert("except", stateEcho[Int, Int].except((_, _) => None), c, 1)(
    Lst(c, Str("1")),
    Lst(c, Null()),
  )

  checkConvert("orElse", stateEcho[Int, Int].orElse(stateEcho), c, 1)(
    Lst(Lst(c, Str("1")), Str("1")),
    Lst(Lst(c, Null()), Null()),
  )

  checkConvert("noTypos", stateEcho[Int, OneParam].noTypos, c, 1)(
    Lst(c, Str("1")),
    Lst(c, Null()),
  )

  checkConvert(
    "section renames",
    stateEcho[Int, OneParam].withSectionRenames("x" -> "y"),
    Obj("x" -> c),
    1,
  )(Lst(Obj("y" -> c), Str("1")), Lst(Obj("y" -> c), Null()))

  checkConvert(
    "canBuildOptionT",
    ConfDecoderExT.canBuildOptionT(stateEcho[Int, Int]),
    c,
    1,
  )(Lst(c, Str("1")), Lst(c, Null()))

  checkConvert(
    "canBuildOption",
    ConfDecoderExT.canBuildOption(stateEcho[Int, Int]),
    c,
    Some(1),
  )(Lst(c, Str("1")), Lst(c, Null()))

  checkConvert(
    "canBuildEither, left",
    ConfDecoderExT.canBuildEither(stateEcho[Int, Int], stateEcho[String, String]),
    c,
    Left(1),
  )(Lst(Lst(c, Str("1")), Null()), Lst(Lst(c, Null()), Null()))

  checkConvert(
    "canBuildEither, right",
    ConfDecoderExT.canBuildEither(stateEcho[Int, Int], stateEcho[String, String]),
    c,
    Right("b"),
  )(Lst(Lst(c, Null()), Str("b")), Lst(Lst(c, Null()), Null()))

  checkConvert(
    "canBuildEitherT",
    ConfDecoderExT.canBuildEitherT(stateEcho[Int, Int], stateEcho[Int, String]),
    c,
    1,
  )(Lst(Lst(c, Str("1")), Str("1")), Lst(Lst(c, Null()), Null()))

  checkConvert(
    "canBuildSeqT",
    ConfDecoderExT
      .canBuildSeqT[Int, Int, List](stateEcho, implicitly, implicitly),
    Lst(c),
    1,
  )(Lst(Lst(c, Str("1"))), Lst(Lst(c, Null())))

  checkConvert(
    "canBuildSeq",
    ConfDecoderExT.canBuildSeq[Int, List](stateEcho, implicitly, implicitly),
    Lst(c),
    List(1),
  )(Lst(Lst(c, Null())), Lst(Lst(c, Null())))

  checkConvert(
    "canBuildStringMapT",
    ConfDecoderExT
      .canBuildStringMapT[Int, Int, Map](stateEcho, implicitly, implicitly),
    Obj("k" -> c),
    1,
  )(Obj("k" -> Lst(c, Str("1"))), Obj("k" -> Lst(c, Null())))

  checkConvert(
    "canBuildStringMap",
    ConfDecoderExT.canBuildStringMap[Int, Map](stateEcho, implicitly, implicitly),
    Obj("k" -> c),
    Map("k" -> 1),
  )(Obj("k" -> Lst(c, Null())), Obj("k" -> Lst(c, Null())))

  checkConvert(
    "ConfCodecExT",
    new ConfCodecExT[Int, Int](ConfEncoder.IntEncoder, stateEcho),
    c,
    1,
  )(Lst(c, Str("1")), Lst(c, Null()))

  test("convert with state: derived") {
    implicit val field: ConfDecoderEx[Int] = stateEcho
    val dec = generic.deriveDecoderEx(DeriveConfDecoderExSuite.Parent())
    val state = Some(DeriveConfDecoderExSuite.Parent(a = 5))
    val withState = Obj("a" -> Lst(c, Str("5")))
    val withoutState = Obj("a" -> Lst(c, Str("1")))
    assertEquals(dec.convert(state, Obj("a" -> c)), withState)
    assertEquals(dec.convert(None, Obj("a" -> c)), withoutState)
    assertEquals(dec.convert(state, Obj("b" -> c)), Obj("b" -> c))
  }

}

object DeriveConfDecoderExSuite {
  @annotation.SectionRename("x", "a")
  case class Renamed(a: Int = 1)
  object Renamed {
    implicit val surface: generic.Surface[Renamed] = generic.deriveSurface
  }

  case class Parent(a: Int = 1, b: String = "b")
  object Parent {
    implicit val surface: generic.Surface[Parent] = generic.deriveSurface
  }
}
