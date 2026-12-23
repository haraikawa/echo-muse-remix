# Echo Muse Dashboard Remix

Echo Show 5 第2世代を机に置いて、時間、天気、次の予定、タスク、目標を一目で確認するための改造例です。画面右のアバターをタップして Muse と話せます。

**開発者向けのアルファ版です。** 現行版は [muse-gadget-android v0.1.0](https://github.com/nuitsjp/muse-gadget-android/releases/tag/v0.1.0) に音声専用サブ対応の [side.1](sdk/README.md) を加えています。アプリと SDK の両方に差分を適用してください。

 [Atsushi Nakamura さんの echo-muse](https://github.com/nuitsjp/echo-muse) に差分を適用してビルドします。音声接続、ウェイクワード、ペアリング、アバター表示と会話画面の基本レイアウトは上流を継承しています。[原作者の導入記事](https://zenn.dev/nuits_jp/articles/2026-12-19-echo-show-5-muse) も参照してください。

| やりたいこと | 最初の設定 |
| --- | --- |
| 端末だけでタスクを管理する | 初期設定で「端末内タスクを使う」を選択。Muse の登録は不要です |
| Google カレンダー、Google Tasks、Muse の目標を表示する | [連携の設定と Muse に渡す文面](MUSE.md) |
| 声やボタンで写真を撮る | ペアリング後「設定 → カメラ」で有効化。初期状態はオフです |
| 自宅の音楽を再生する | [任意の音楽サーバー](#任意の音楽サーバー) |

画面は横置きの 960×480、日本時間を想定しています。BIZ UDPゴシック、アプリランチャー、夜間表示、メモと音楽プレイヤーを含みます。必要な部分だけ取り出して改造できます。

[公開前の検証結果と監査範囲](AUDIT.md)

## 導入前に

- Amazon、Muse 公式の Echo 対応ではありません。LineageOS 18.1 導入済みの環境を想定しています。OS 変更で端末の起動不能やデータ消失が起こり得ます。復旧方法を確認してください。
- この公開版はビルドと自動テストまで確認しています。実機での動作報告は別構成の個人版のものです。公開版の実機通話、Google Tasks、音声メモ、メインへの引き継ぎは未検証です。
- この差分は上流と同じアプリIDを使います。アンインストールでペアリングやタスク、メモが消えます。別署名のAPKで上書きできない場合に安易に削除しないでください。
- 音声操作は近くの人も利用でき、Muse の連携権限に影響します。構造化したボタン操作にも、外部の予定名やタスク名などを Muse が命令と取り違えるプロンプト注入のリスクが残ります。共有端末では権限を絞ってください。詳しくは [連携の制約](MUSE.md#制約と確認方法) を参照してください。

## 適用手順

JDK 17、Android SDK Platform 35、Git を用意し、ANDROID_HOME を設定してください。以下は PowerShell の例です。作業用の親フォルダを用意してから、3つのリポジトリを新規取得します。旧版の作業フォルダとは分けてください。

| 取得先 | 固定版 | 適用するファイル |
| --- | --- | --- |
| echo-muse | [447781e](https://github.com/nuitsjp/echo-muse/tree/447781e1d2dffd34833b582a90a97f4d11cd53b2) | dashboard.patch と overlay/app |
| echo-muse/sdk | [v0.1.0](https://github.com/nuitsjp/muse-gadget-android/tree/1dbb81c34e64481b95f1b26e659d280a942a209b) | sdk/voice-side.patch |

~~~powershell
cd C:\work
~~~

~~~powershell
$ErrorActionPreference = "Stop"
function Invoke-RemixGit {
    & git @args
    if ($LASTEXITCODE -ne 0) { throw "Git operation failed" }
}
Invoke-RemixGit clone -c core.autocrlf=false https://github.com/haraikawa/echo-muse-remix.git echo-muse-remix
Invoke-RemixGit clone -c core.autocrlf=false https://github.com/nuitsjp/echo-muse.git echo-muse
Invoke-RemixGit -C echo-muse checkout --detach 447781e1d2dffd34833b582a90a97f4d11cd53b2
Invoke-RemixGit clone -c core.autocrlf=false --branch v0.1.0 --depth 1 https://github.com/nuitsjp/muse-gadget-android.git echo-muse/sdk
if ((Invoke-RemixGit -C echo-muse/sdk rev-parse HEAD) -ne "1dbb81c34e64481b95f1b26e659d280a942a209b") { throw "SDK version mismatch" }
Invoke-RemixGit -C echo-muse apply --check ../echo-muse-remix/dashboard.patch
Invoke-RemixGit -C echo-muse/sdk apply --check ../../echo-muse-remix/sdk/voice-side.patch
Invoke-RemixGit -C echo-muse apply ../echo-muse-remix/dashboard.patch
Invoke-RemixGit -C echo-muse/sdk apply ../../echo-muse-remix/sdk/voice-side.patch
Copy-Item -Path .\echo-muse-remix\overlay\app -Destination .\echo-muse -Recurse -Force
~~~

~~~powershell
cd C:\work\echo-muse
~~~

~~~powershell
.\gradlew.bat :app:assembleDebug :app:testDebugUnitTest :app:lintDebug :sdk:media-rtc:testDebugUnitTest --tests "*VoiceSideChatTest" --tests "*CallSilenceTimerTest" --tests "*SpeechActivityTest"
~~~

初回は依存関係のダウンロードが必要です。APK は app/build/outputs/apk/debug/app-debug.apk に生成されます。端末へのインストールとペアリングは[対象版の README](https://github.com/nuitsjp/echo-muse/tree/447781e1d2dffd34833b582a90a97f4d11cd53b2) を参照してください。

既存の環境から更新する場合は同じ署名鍵を使い、データ復旧手段を確認してください。古いペアリング情報に pairing_id がない場合は再ペアリングが必要になることがあります。更新後の確認方法と次回のSDK更新手順は [SDK の差分と移行時の注意](sdk/README.md) を参照してください。

## タスクとダッシュボード

「設定 → タスクの保存先」で切り替えます。切り替えてもデータは移動しません。タイマーの記録は保存先ごとに端末内で管理します。

- **Google Tasks** は Muse 経由の試験機能です。Google Tasks にアクセスできる Muse が必要です。既定リストで今日が期限の親タスクと直下の子を表示し、完了と解除だけを依頼できます。操作は実際のタスクに反映されるので、最初はテスト用タスクで確認してください。追加・改名は Google Tasks 側で行います。
- **この端末のみ** では親と子の追加、編集、削除、見積と完了操作ができます。未完了は翌日にも残ります。端末内のタスク操作は Muse に送信しません。Muse 側で Google Tasks の配信も停止したい場合は、定期ジョブの対象から tasks を外してください。
- カレンダーはメインの1つが初期設定です。Muse 側から30分ごとに更新できます。設定画面の「連携 → 今すぐ更新」や各欄の更新ボタンでも読み込みを依頼できます。失敗したら表示時刻を確認してください。
- 地域の設定には HeartRails、地名検索と予報には Open-Meteo を使います。予定名や目標は待機画面に表示され、端末内にも残ります。

## 音声とカメラ

音声と写真は更新用とは別の音声専用サブチャットを使います。音声の宛先を確認できなければ接続を止めます。「メインで話して」などと頼むと発言の抜粋が表示されます。「本人です・送る」を押すとメインに抜粋を渡し、通話はサブで続きます。本人確認は自己申告です。画像はこの引き継ぎに含めません。

1. カメラを使う場合だけ「設定 → カメラ」で権限を許可します。「端末で試写」は端末だけで5秒表示します。
2. 音声通話を始めて「写真撮りたい」と単独で言うか「撮影」を押します。撮影中と表示して1枚撮ります。会話開始時は撮影しません。
3. 撮影後10秒以内に「これ何？」などと聞くと写真と質問を送ります。自動判定が外れた場合、発言後に「写真を送る」を押せます。質問も送信操作もなければ破棄し、通話終了時にも破棄します。

写真は端末のファイルに保存しません。送信すると音声用サブに渡り、Muse 側の履歴に残る可能性があります。「Muse受付」は通信の受付を示し、スマホでの表示や内容認識までは保証しません。撮影や送信の誤認識を避けたい場合はオフのままにしてください。camera.snapshot は状態確認のみで、外部からシャッターを切ることはできません。

## 改造の起点

[追加コード](overlay/app/src/main/java/jp/nuits/echomuse/ui) と [既存4ファイルの差分](dashboard.patch) に分かれています。

| 対象 | ファイル |
| --- | --- |
| 画面配置、ランチャー、更新 | DeskPanel.kt、MainActivity.kt |
| 連携仕様、受信、保存 | DashboardWire.kt、DashboardInbox.kt、MuseDashboard.kt、EchoMuseService.kt |
| タスクとタイマー | TaskPanel.kt、TaskActions.kt、TaskRepository.kt、LocalTaskEditor.kt |
| 音声、カメラ | VoiceRouting.kt、VoiceCaptions.kt、EchoCamera.kt、PhotoRequest.kt |
| 夜間表示、音楽 | NightControl.kt、NightSchedule.kt、MusicPanel.kt、MusicSource.kt |

## クイックメモ

左のメモボタンで開く1枚のメモです。端末内に自動保存されます。「かな」はひらがな簡易入力で、「ABC」は端末のキーボードを呼び出します。全消去には確認が必要です。

ペアリング済みなら「Hey Muse、Echoのメモに牛乳を買うと残して」と頼めます。端末の memo.append は追記専用で、既存の本文を応答に含めません。1回1000文字、全体8000文字までです。音声の内容はMuseが処理します。音声からの実行は未検証です。秘密情報は入れないでください。

## 音楽を探す

- ライブラリの「検索」で曲名、歌手、アルバム、フォルダをまとめて検索します。空白区切りで絞り込めます。端末に入っているキーボードを使います。曲名でその曲から再生します。右側の歌手名（›）をタップすれば、その歌手の全アルバムの曲だけを開けます。
- 「歌手」で歌手名を選び、「全曲再生」で表示順の先頭から、または「シャッフル」で全曲をランダムな順番で再生できます。どちらも1曲リピートは解除します。アルバム・フォルダ内と検索結果にも同じボタンがあります。検索結果で直接押す場合、対象は表示中の全検索結果です。再生画面では曲名下の歌手・アルバム欄からも、その歌手の全曲を開けます。
- 「曲」「歌手」「アルバム」「フォルダ」の各一覧で、左端の余白から上下に滑らせると索引が現れます。指を離すと消えます。該当項目のある行だけが並びます。英字は A〜Z、数字・記号は #、読みが未登録の漢字は「漢」です。かなの表記ゆれや一部の別名は MusicIndex.kt で処理します。
- 「音声検索」を押し、Muse との通話で歌手名などを一言話して終了すると検索結果が開きます。通常の Muse 通話でも「米津玄師の曲をかけて」「YOASOBIをシャッフルで」「次の曲」「音楽を止めて」などを受け付けます。最後に認識した操作が通話終了時に反映されます。停止の指示は再開位置を保持する一時停止です。
- 音声は既存の Muse 音声チャットで処理されます。本人側の字幕が届かない場合は動作せず、会話の内容が操作として誤認されることもあります。文字検索は取得済みの楽曲情報を端末内で検索します。動作確認の範囲は[検証記録](AUDIT.md)を参照してください。

### Muse が別の音楽サービスを開こうとする場合

音声専用サブで「この Echo で音楽を頼んだら device.guide を読み、内蔵プレイヤーを優先して。明示的に指定しない限り Spotify など外部サービスを使わないで」と伝えてください。Echo 側のガイドだけでは Muse のサービス選択を強制できません。

- 音声通話中だけ music.search（query）、music.play（query と任意の真偽値 shuffle）、music.control（action）、music.nowplaying（引数なし）を受け付けます。ダッシュボードの操作とは別です。
- music.search は曲名、歌手、アルバムを最大5件返します。全曲からランダム再生する場合は query に *、shuffle に true を指定します。action は pause / resume / next / previous / restart です。
- 通話中に受理した最後の再生操作を、通話終了時に実行します。字幕判定との重複を抑えます。操作受付は再生成功を保証しません。
- 音声サブとの通話が有効な間に限定していますが、SDK から個々のコマンドを送信したチャットの ID は取得できません。通話中はペアリング済みの別経路からも操作できる可能性があります。

## 任意の音楽サーバー

[music-server](music-server) は Linux、Docker Compose、OpenSSL、ホームディレクトリの Music フォルダを想定した例。既存の曲は読み取り専用でマウントし、WMA の変換結果は別のキャッシュに保存します。

- 信頼するLAN内のみで使用してください。環境変数 MUSIC_IP にサーバーの固定LAN IPv4、MUSIC_LAN に許可するサブネットのCIDRを指定します。公開インターネットには露出させないでください。
- music-server ディレクトリで setup.sh の内容を確認して実行すると、自己署名証明書と専用のアクセスキーを初回に生成し、TCP 18443 で配信します。IPを変える場合は証明書も更新してください。
- Echo 側はアプリ専用領域の files/music-access.json から host（同じIPv4）、cert（server.crt のPEM全文）、key（access の値）を読みます。実ファイルは各自で安全に登録してください。server.key はサーバー外に出さないでください。
- 元の自宅構成での動作確認後、公開用に接続先を設定式に変更しました。公開用の構成は各自のLANで検証してください。

## ライセンス

上流の著作権表示と [MIT License](LICENSE) を保持しています。[第三者ライセンス](THIRD_PARTY_NOTICES.md) と [フォントのSIL OFL 1.1](FONT-LICENSE.txt) も確認してください。上流のネイティブバイナリ、ビルド済みAPK、音源、アバター、認証情報はこの配布物には含めていません。
