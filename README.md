# CLANNAD「古河渚」ライブ壁紙（Android 17対応）

Android 17 / API 37向けに再構成したライブ壁紙プロジェクトです。アプリ内ではAndroid本体の壁紙を変更せず、同じ描画Rendererでキャラクター・背景・時計を表示します。

## このリポジトリに含むもの

- 新たに作成・再構成したJavaコード、Manifest、設定画面、ビルド用スクリプト
- 元APKから抽出した画像・XML素材
- Android Studio用Gradleプロジェクトと[実機確認レポート](ANDROID17_TEST_REPORT.md)

**元アプリの全ソースコードではありません。** 元のJava/Kotlinプロジェクトは提供されていなかったため、既存ライブラリや画面の一部は元APK内のDEXとして利用しています。ビルド時に`tools/package_legacy_apk.py`が必要な箇所を一時的にSmaliへ逆アセンブルして修正し、再アセンブルします。Smaliファイルや元APKはこのリポジトリに含めていません。したがって、元APKなしではビルドできません。

## ビルド

必要な環境はJDK 17、Android SDK Platform 37、Build Tools 36.0.0です。

1. `local.properties`を作成し、`sdk.dir`にAndroid SDKの場所を設定します。
2. 元の`jp.co.prot.wallpaper.nagisa.apk`をプロジェクト直下へ配置します。このAPKはライブラリとコンパイル済みリソースを引き継ぐために使います。公開リポジトリには追加しないでください。
3. 次を実行します。

```sh
./gradlew buildLegacyDebug
```

生成APKは`app/build/outputs/apk/debug/nagisa-api37-debug.apk`です。ローカルのdebug鍵で署名するため、新規インストール用です。元の開発者鍵で署名されたインストールへの上書き更新には使えません。

## アプリ内ホーム画面

ランチャーから全画面のアプリ内ホームを開けます。ライブ壁紙とアプリ内画面は共通の`WallpaperRenderer`を使います。キャラクター、背景、時計などの設定は共通Preferencesに保存されます。アプリ内モードから`WallpaperManager.setResource`、`setBitmap`、`setStream`は呼び出しません。「ライブ壁紙」ボタンを選ぶとAndroid標準の壁紙選択画面を開きます。

## 外部通信・トラッカーの静的確認

Javaコードと元APKのDEXを確認した範囲では、Firebase Analytics、Crashlytics、広告SDKなどの一般的な解析・広告SDKは見つかっていません。ただし、外部通信が一切ないという意味ではありません。

- Google Playのライセンス確認コードは`ANDROID_ID`をライセンス用IDの生成に利用し、Google Playのライセンスサービスへ確認を依頼します。
- 元のライセンスライブラリには`sp.v-motto.jp/d/license/...`へのHTTP要求と、製品ID・バージョン・保存済みライセンストークンを含むライセンス用ブラウザー画面があります。これは解析SDKではなくライセンス確認用の処理です。該当URLはHTTPSではありません。
- APKのManifestに`INTERNET`権限はありません。通常、アプリ自身からのHTTP要求はAndroidにブロックされますが、ライセンス画面からブラウザーを開く処理は別経路です。

これはコードとManifestの静的確認です。実機の通信パケット採取は行っていません。

## Android 17での確認状況

Sony XQ-FS44（Android 17 / API 37）で、アプリ内ホームの起動と標準ライブ壁紙プレビューの描画を確認しました。アプリプロセス停止後からプレビューを起動した場合も確認済みです。実機で「壁紙を設定」は押していないため、適用後の長時間動作、画面回転、長時間メモリ挙動は未検証です。詳細は[実機確認レポート](ANDROID17_TEST_REPORT.md)を参照してください。

## APKリリース

[GitHub Releases](https://github.com/Kdroidwin/CLANNAD-Nagisa-live-wallpaper/releases)からAPKを取得できます。リリースAPKもローカルdebug鍵で署名されており、新規インストール用です。
