# 音声サブ対応 side.1

このリポジトリでは [muse-gadget-android v0.1.0](https://github.com/nuitsjp/muse-gadget-android/tree/1dbb81c34e64481b95f1b26e659d280a942a209b) のソースを利用します。SDK 全体やビルド済みバイナリは収録していません。[導入手順](../README.md#適用手順) に沿ってアプリと SDK の両方にパッチを当ててください。

## 変更範囲

[voice-side.patch](voice-side.patch) は media-rtc の実装2ファイルとテスト1ファイルに適用します。core、wakeword は上流のままです。アプリの Gradle 設定は echo-muse/sdk を複合ビルドとして参照します。

- 通話ごとに RealtimeVoiceCall を生成し、runInSideChat で音声専用サブを指定します。通話の開始・終了に同じ thread_id を付けます。サーバーから一致するIDを受け取るまで通話のマイク音声を送らず、確認できなければ通話を終了します。メインへの自動切り替えはありません。
- 音声ストリームから本人側の確定字幕と発話IDをアプリに通知します。読み上げた内容だけで話者本人を認証する機能はありません。通話中に届いた個々のデバイス操作の送信元チャットも独立には検証できません。
- 撮影の可否、音楽の再生、会話の引き継ぎ、予定やタスクの処理はアプリ側で管理します。写真は SDK の sendImage で送信し、受領応答の宛先も照合します。音声用とダッシュボード更新用は別のサブを使います。
- SDK のコマンド受付は宣言したフィールドを抽出します。外側の余分なフィールドは無視されます。display.dashboard の data 内の JSON にはアプリの型・操作・宛先の検査を適用します。手動送信の受付とタスクの変更完了は別々に確認します。
- 上流の他アプリ操作、システムの明るさと音量の変更、通知へのアクセスはこの構成では使いません。sound.play は短い効果音用です。内蔵ライブラリは music.* を使用します。

## 更新後の確認

1. Echo が接続したら Muse から echomuse.health を呼び、sdk_version が v0.1.0、voice_extension が side.1 であることを確認します。従来の device.health は予約名のため使用しません。
2. カメラをオフにしたまま通話し、音声専用サブへの着信を確認します。音声コマンドの試験には music.nowplaying を使えます。
3. [ダッシュボード連携](../MUSE.md) の手動更新と30分後の定期受信を確認します。連携ジョブを重複して作らないようにしてください。

## SDK を更新するとき

[Muse 通信部品の案内](https://echo-muse.dev/notes/muse-gadget-android) と[正式リリース](https://github.com/nuitsjp/muse-gadget-android/releases) を確認してください。この構成はローカルの SDK ソースを参照するため、Gradle のバージョン文字列の変更だけでは更新されません。新しい作業フォルダで SDK の版を固定し、音声サブの標準対応の有無と差分の適用可否を調べ、版の表示とテストを更新します。パッチが合わない場合は、通話先の確認を外して使わないでください。

[SDK の MIT ライセンス](LICENSE) と [上流の第三者ライセンス](https://github.com/nuitsjp/muse-gadget-android/blob/v0.1.0/THIRD_PARTY_NOTICES.md) も参照してください。
