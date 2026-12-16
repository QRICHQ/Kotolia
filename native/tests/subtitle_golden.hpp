// Exact UTF-8 output of SubtitleExporter at 73c9254 for the rows in subtitle_tests.cpp.
#pragma once
namespace golden {
constexpr auto ass_bilingual_false = R"kt([Script Info]
ScriptType: v4.00+
PlayResX: 1280
PlayResY: 720
WrapStyle: 0

[V4+ Styles]
Format: Name, Fontname, Fontsize, PrimaryColour, SecondaryColour, OutlineColour, BackColour, Bold, Italic, Underline, StrikeOut, ScaleX, ScaleY, Spacing, Angle, BorderStyle, Outline, Shadow, Alignment, MarginL, MarginR, MarginV, Encoding
Style: S1,Arial,32,&H00FF8B5E,&H00FFFFFF,&H00000000,&H80000000,0,0,0,0,100,100,0,0,1,2,1,2,24,24,32,1
Style: S2,Arial,32,&H004AB4F0,&H00FFFFFF,&H00000000,&H80000000,0,0,0,0,100,100,0,0,1,2,1,2,24,24,32,1
Style: S3,Arial,32,&H009EC539,&H00FFFFFF,&H00000000,&H80000000,0,0,0,0,100,100,0,0,1,2,1,2,24,24,32,1
Style: S4,Arial,32,&H00755DE8,&H00FFFFFF,&H00000000,&H80000000,0,0,0,0,100,100,0,0,1,2,1,2,24,24,32,1
Style: S5,Arial,32,&H00FF7B9E,&H00FFFFFF,&H00000000,&H80000000,0,0,0,0,100,100,0,0,1,2,1,2,24,24,32,1
Style: S6,Arial,32,&H00F0C94C,&H00FFFFFF,&H00000000,&H80000000,0,0,0,0,100,100,0,0,1,2,1,2,24,24,32,1

[Events]
Format: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text
Dialogue: 0,0:00:00.00,0:00:01.02,S1,,0,0,32,,一\None
Dialogue: 1,0:00:00.22,0:00:01.42,S2,,0,0,142,,\{two\}\\n\Nline
Dialogue: 0,0:00:01.42,1:00:00.00,S3,,0,0,32,,同時🎼
Dialogue: 1,0:00:01.42,1:00:00.00,S1,,0,0,142,,测试\N A\N \NB\NC
Dialogue: 0,1:00:00.00,1:00:03.00,S6,,0,0,32,,完了\Nfinish
)kt";
constexpr auto ass_originalOnly_false = R"kt([Script Info]
ScriptType: v4.00+
PlayResX: 1280
PlayResY: 720
WrapStyle: 0

[V4+ Styles]
Format: Name, Fontname, Fontsize, PrimaryColour, SecondaryColour, OutlineColour, BackColour, Bold, Italic, Underline, StrikeOut, ScaleX, ScaleY, Spacing, Angle, BorderStyle, Outline, Shadow, Alignment, MarginL, MarginR, MarginV, Encoding
Style: S1,Arial,32,&H00FF8B5E,&H00FFFFFF,&H00000000,&H80000000,0,0,0,0,100,100,0,0,1,2,1,2,24,24,32,1
Style: S2,Arial,32,&H004AB4F0,&H00FFFFFF,&H00000000,&H80000000,0,0,0,0,100,100,0,0,1,2,1,2,24,24,32,1
Style: S3,Arial,32,&H009EC539,&H00FFFFFF,&H00000000,&H80000000,0,0,0,0,100,100,0,0,1,2,1,2,24,24,32,1
Style: S4,Arial,32,&H00755DE8,&H00FFFFFF,&H00000000,&H80000000,0,0,0,0,100,100,0,0,1,2,1,2,24,24,32,1
Style: S5,Arial,32,&H00FF7B9E,&H00FFFFFF,&H00000000,&H80000000,0,0,0,0,100,100,0,0,1,2,1,2,24,24,32,1
Style: S6,Arial,32,&H00F0C94C,&H00FFFFFF,&H00000000,&H80000000,0,0,0,0,100,100,0,0,1,2,1,2,24,24,32,1

[Events]
Format: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text
Dialogue: 0,0:00:00.00,0:00:01.02,S1,,0,0,32,,one
Dialogue: 1,0:00:00.22,0:00:01.42,S2,,0,0,142,,\{two\}\\n\Nline
Dialogue: 0,0:00:01.42,1:00:00.00,S3,,0,0,32,,同時🎼
Dialogue: 1,0:00:01.42,1:00:00.00,S1,,0,0,142,, A\N \NB\NC
Dialogue: 0,1:00:00.00,1:00:03.00,S6,,0,0,32,,finish
)kt";
constexpr auto ass_translatedOnly_false = R"kt([Script Info]
ScriptType: v4.00+
PlayResX: 1280
PlayResY: 720
WrapStyle: 0

[V4+ Styles]
Format: Name, Fontname, Fontsize, PrimaryColour, SecondaryColour, OutlineColour, BackColour, Bold, Italic, Underline, StrikeOut, ScaleX, ScaleY, Spacing, Angle, BorderStyle, Outline, Shadow, Alignment, MarginL, MarginR, MarginV, Encoding
Style: S1,Arial,32,&H00FF8B5E,&H00FFFFFF,&H00000000,&H80000000,0,0,0,0,100,100,0,0,1,2,1,2,24,24,32,1
Style: S2,Arial,32,&H004AB4F0,&H00FFFFFF,&H00000000,&H80000000,0,0,0,0,100,100,0,0,1,2,1,2,24,24,32,1
Style: S3,Arial,32,&H009EC539,&H00FFFFFF,&H00000000,&H80000000,0,0,0,0,100,100,0,0,1,2,1,2,24,24,32,1
Style: S4,Arial,32,&H00755DE8,&H00FFFFFF,&H00000000,&H80000000,0,0,0,0,100,100,0,0,1,2,1,2,24,24,32,1
Style: S5,Arial,32,&H00FF7B9E,&H00FFFFFF,&H00000000,&H80000000,0,0,0,0,100,100,0,0,1,2,1,2,24,24,32,1
Style: S6,Arial,32,&H00F0C94C,&H00FFFFFF,&H00000000,&H80000000,0,0,0,0,100,100,0,0,1,2,1,2,24,24,32,1

[Events]
Format: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text
Dialogue: 0,0:00:00.00,0:00:01.02,S1,,0,0,32,,一
Dialogue: 0,0:00:01.42,1:00:00.00,S1,,0,0,32,,测试
Dialogue: 0,1:00:00.00,1:00:03.00,S6,,0,0,32,,完了
)kt";
constexpr auto ass_translatedOnly_true = R"kt([Script Info]
ScriptType: v4.00+
PlayResX: 1280
PlayResY: 720
WrapStyle: 0

[V4+ Styles]
Format: Name, Fontname, Fontsize, PrimaryColour, SecondaryColour, OutlineColour, BackColour, Bold, Italic, Underline, StrikeOut, ScaleX, ScaleY, Spacing, Angle, BorderStyle, Outline, Shadow, Alignment, MarginL, MarginR, MarginV, Encoding
Style: S1,Arial,32,&H00FF8B5E,&H00FFFFFF,&H00000000,&H80000000,0,0,0,0,100,100,0,0,1,2,1,2,24,24,32,1
Style: S2,Arial,32,&H004AB4F0,&H00FFFFFF,&H00000000,&H80000000,0,0,0,0,100,100,0,0,1,2,1,2,24,24,32,1
Style: S3,Arial,32,&H009EC539,&H00FFFFFF,&H00000000,&H80000000,0,0,0,0,100,100,0,0,1,2,1,2,24,24,32,1
Style: S4,Arial,32,&H00755DE8,&H00FFFFFF,&H00000000,&H80000000,0,0,0,0,100,100,0,0,1,2,1,2,24,24,32,1
Style: S5,Arial,32,&H00FF7B9E,&H00FFFFFF,&H00000000,&H80000000,0,0,0,0,100,100,0,0,1,2,1,2,24,24,32,1
Style: S6,Arial,32,&H00F0C94C,&H00FFFFFF,&H00000000,&H80000000,0,0,0,0,100,100,0,0,1,2,1,2,24,24,32,1

[Events]
Format: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text
Dialogue: 0,0:00:00.00,0:00:01.02,S1,,0,0,32,,一
Dialogue: 1,0:00:00.22,0:00:01.42,S2,,0,0,142,,\{two\}\\n\Nline
Dialogue: 0,0:00:01.42,1:00:00.00,S3,,0,0,32,,同時🎼
Dialogue: 1,0:00:01.42,1:00:00.00,S1,,0,0,142,,测试
Dialogue: 0,1:00:00.00,1:00:03.00,S6,,0,0,32,,完了
)kt";
constexpr auto srt_bilingual_false = R"kt(1
00:00:00,000 --> 00:00:01,015
一
one

2
00:00:00,215 --> 00:00:01,415
{two}\n
line

3
00:00:01,415 --> 01:00:00,000
同時🎼

4
00:00:01,415 --> 01:00:00,000
测试
 A
B
C

5
00:59:59,995 --> 01:00:02,999
完了
finish

)kt";
constexpr auto srt_originalOnly_false = R"kt(1
00:00:00,000 --> 00:00:01,015
one

2
00:00:00,215 --> 00:00:01,415
{two}\n
line

3
00:00:01,415 --> 01:00:00,000
同時🎼

4
00:00:01,415 --> 01:00:00,000
A
B
C

5
00:59:59,995 --> 01:00:02,999
finish

)kt";
constexpr auto srt_translatedOnly_false = R"kt(1
00:00:00,000 --> 00:00:01,015
一

2
00:00:01,415 --> 01:00:00,000
测试

3
00:59:59,995 --> 01:00:02,999
完了

)kt";
constexpr auto srt_translatedOnly_true = R"kt(1
00:00:00,000 --> 00:00:01,015
一

2
00:00:00,215 --> 00:00:01,415
{two}\n
line

3
00:00:01,415 --> 01:00:00,000
同時🎼

4
00:00:01,415 --> 01:00:00,000
测试

5
00:59:59,995 --> 01:00:02,999
完了

)kt";
}
