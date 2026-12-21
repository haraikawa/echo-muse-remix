# Echo Muse Dashboard Remix

Echo Show 5 第2世代を机に置いて、時間、天気、次の予定、タスク、目標を一目で確認するための改造例です。画面右のアバターをタップして Muse と話せます。

**開発者向けのアルファ版です。** [Atsushi Nakamura さんの echo-muse](https://github.com/nuitsjp/echo-muse) に差分を適用してビルドします。音声接続、ウェイクワード、ペアリング、アバター表示と会話画面の基本レイアウトは上流を継承しています。[原作者の導入記事](https://zenn.dev/nuits_jp/articles/2026-12-19-echo-show-5-muse) も参照してください。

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
- 実機で確認したのは別構成の個人版です。この公開用の組み合わせ、Google Tasks との往復、音声メモ、メインへの引き継ぎは実機未検証です。
- この差分は上流と同じアプリIDを使います。アンインストールでペアリングやタスク、メモが消えます。別署名のAPKで上書きできない場合に安易に削除しないでください。
- 音声操作は近くの人も利用でき、Muse の連携権限に影響します。構造化したボタン操作にも、外部の予定名やタスク名などを Muse が命令と取り違えるプロンプト注入のリスクが残ります。共有端末では権限を絞ってください。詳しくは [連携の制約](MUSE.md#制約と確認方法) を参照してください。

## 適用手順

上流の [a3bbd45](https://github.com/nuitsjp/echo-muse/tree/a3bbd455ac6d8755add73a12673a171af20221e3) で検証しています。新しい作業用フォルダにこのリポジトリを echo-muse-remix という名前で置き、隣に上流を取得します。以下は PowerShell 用です。手元の変更がある既存フォルダには上書きしないでください。

```powershell
cd C:\work
git clone https://github.com/haraikawa/echo-muse-remix.git echo-muse-remix
```

```powershell
git clone -c core.autocrlf=false https://github.com/nuitsjp/echo-muse.git echo-muse
git -C echo-muse checkout --detach a3bbd455ac6d8755add73a12673a171af20221e3
git -C echo-muse apply --check ../echo-muse-remix/dashboard.patch
```

チェックが通ったら以下を実行します。

```powershell
git -C echo-muse apply ../echo-muse-remix/dashboard.patch
Copy-Item -Path .\echo-muse-remix\overlay\app -Destination .\echo-muse -Recurse -Force
```

```powershell
cd C:\work\echo-muse
```

```powershell
.\gradlew.bat testDebugUnitTest assembleDebug
```

JDK 17 と Android SDK Platform 35 を用意し、ANDROID_HOME に SDK の場所を指定します。初回のビルドには依存関係のダウンロードが必要です。APK は echo-muse/app/build/outputs/apk/debug/app-debug.apk に生成されます。端末へのインストール、SDKトークンの登録とペアリングは[対象版の README](https://github.com/nuitsjp/echo-muse/tree/a3bbd455ac6d8755add73a12673a171af20221e3) を参照してください。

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

## 任意の音楽サーバー

[music-server](music-server) は Linux、Docker Compose、OpenSSL、ホームディレクトリの Music フォルダを想定した例。既存の曲は読み取り専用でマウントし、WMA の変換結果は別のキャッシュに保存します。

- 信頼するLAN内のみで使用してください。環境変数 MUSIC_IP にサーバーの固定LAN IPv4、MUSIC_LAN に許可するサブネットのCIDRを指定します。公開インターネットには露出させないでください。
- music-server ディレクトリで setup.sh の内容を確認して実行すると、自己署名証明書と専用のアクセスキーを初回に生成し、TCP 18443 で配信します。IPを変える場合は証明書も更新してください。
- Echo 側はアプリ専用領域の files/music-access.json から host（同じIPv4）、cert（server.crt のPEM全文）、key（access の値）を読みます。実ファイルは各自で安全に登録してください。server.key はサーバー外に出さないでください。
- 元の自宅構成での動作確認後、公開用に接続先を設定式に変更しました。公開用の構成は各自のLANで検証してください。

## ライセンス

上流の著作権表示と [MIT License](LICENSE) を保持しています。[第三者ライセンス](THIRD_PARTY_NOTICES.md) と [フォントのSIL OFL 1.1](FONT-LICENSE.txt) も確認してください。上流のネイティブバイナリ、ビルド済みAPK、音源、アバター、認証情報はこの配布物には含めていません。
