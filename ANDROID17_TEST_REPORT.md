# Android 17対応・実機確認レポート

## 成果物

- プロジェクト: Android Studioで開けるGradleプロジェクト
- APK: `app/build/outputs/apk/debug/nagisa-api37-debug.apk`
- ビルド設定: compileSdk 37 / targetSdk 37 / minSdk 7 / AGP 9.4.1 / Gradle 9.8.2 / Build Tools 36.0.0
- 出力APK: versionCode 8、versionName 1.7。Build Tools 36のapksignerで署名、zipalignで整列を確認。
- 添付APKにJava/Kotlinソース一式は含まれておらず、ワークスペースにも既存ソースはありませんでした。元APKのDEX、resources.arsc、画面用リソース、全77個の画像/XMLアセットを維持し、独自のJavaソースを追加しています。

## 黒画面の調査と修正

元APKのManifestはversion 1.5、targetSdk 9で、`LiveWPNagisa`サービスに`BIND_WALLPAPER`はありましたが、`android:exported`は明示されていません。旧描画ライブラリのEngineは表示サイズを端末のDisplayMetricsから保持し、描画Canvasの向き・縦横比が合わない場合にフレーム描画を打ち切る処理を持ちます。Engine間で共有される静的状態もありました。

Android 17/API 37のSony XQ-FS44で、インストール済みの元APK 1.5を標準ライブ壁紙プレビューで開くと、プレビュー画面の壁紙領域全体が黒になることを目視で再現しました。戻る操作でプレビューを閉じており、システム壁紙は適用・変更していません。ログには旧ライブラリの描画例外は残っておらず、API 37固有の発火条件までは実機ログで特定できていません。

修正版ではCanvasの実寸を各フレームで使い、Surfaceの有効性とサイズを確認してから描画します。Surface生成・変更時に再描画を要求し、破棄・非表示・Engine破棄時にコールバックを停止します。描画状態、Renderer、HandlerはEngineごとに持たせ、プレビューEngineと通常Engineの共有状態競合を避けます。描画ロジックはWallpaperServiceとアプリ内Viewの共通`WallpaperRenderer`に集約しました。新Serviceには`BIND_WALLPAPER`と明示的な`exported="true"`を設定し、元のwallpaper metadataを維持しています。

旧コードの縦横比ガードはプレビューSurfaceの寸法が端末のDisplayMetricsと異なる場合にフレームを破棄し、黒画面を起こす経路でした。修正版ではSurface Canvasの実寸で描画し、プレビューとアプリ内画面の両方で表示を確認しました。

## 起動クラッシュの根因と修正

最初に出した再構築版v1.6は、起動時に`LegacyWallpaperData`が`AssetManager.open("assets/data/nagisa.xml")`を呼び、`FileNotFoundException`でクラッシュしました。AndroidのAssetManagerには`assets/`以下がルートとして渡るため、正しいパスは`data/nagisa.xml`です。すべてのXML参照を`data/...`、画像参照を`image/...`へ修正しました。

同じ調査で、保持していたGoogle Play LVLがライセンスServiceをactionだけのIntentでbindしていることも判明しました。targetSdk 37ではこの古い呼び出しが例外になるため、元のライセンス検証を維持したままIntentに`com.android.vending`を指定し、Manifestのpackage visibilityも宣言しました。WallpaperService側は保存済みの認証情報だけを検証し、プレビュー中に認証Activityをバックグラウンドから起動しません。

## 追加機能と互換性

- ランチャー起動時に全画面のアプリ内ホームを表示し、同じ`WallpaperRenderer`で背景・キャラクター・アナログ/デジタル時計・日付を描画します。
- スワイプで背景切替、タップまたは上スワイプで設定を開きます。キャラクター、背景、時計、色、サイズ、位置、秒表示を共通SharedPreferencesへ保存します。旧設定キーも読み込みます。
- アプリ内モードには`WallpaperManager.setResource` / `setBitmap` / `setStream`の呼び出しがありません。標準壁紙画面を開く操作はユーザーが「ライブ壁紙」ボタンを押した時だけです。
- Bitmapは共有LRUキャッシュに保持し、Activityのpause中とWallpaperServiceの非表示中は描画を止めます。ライセンス確認クラスと元の設定画面・ライセンス画面は残しています。

## 実施した確認

| 確認 | 結果 |
|---|---|
| 指定Build Toolsの`aapt2 version` | 36.0.0を確認 |
| `./gradlew buildLegacyDebug` | 成功 |
| APK署名 | v1/v2/v3検証成功 |
| APK alignment | zipalign検証成功 |
| Manifest / APK情報 | package名維持、minSdk 7、targetSdk 37、WallpaperService登録を確認 |
| 統合内容 | classes.dex 1個、元の`assets/data` 16個・`assets/image` 61個、`resources.arsc`を確認 |
| Android 17上の元APKプレビュー | 黒画面を再現。壁紙変更なし |
| 最初の再構築版v1.6 | 起動クラッシュを再現。ログで`assets/data/nagisa.xml`のFileNotFoundExceptionを確認 |
| 修正コードのAndroid 17起動 | 端末上で起動し、アプリ内ホームの背景・キャラクター・時計を表示。FATAL EXCEPTIONなし |
| 標準ライブ壁紙プレビュー | API 37端末で背景・キャラクター・時計を表示。プレビュー領域の黒画面なし |
| プロセス停止後のプレビュー起動 | アプリをforce-stopした後に標準プレビューを直接起動。WallpaperServiceのEngineで`onSurfaceCreated`、1080×2340の`onSurfaceChanged`、`onVisibilityChanged(true)`を確認。クラッシュなし |
| アプリ内モードのシステム壁紙 | 起動・プレビュー前後とも`ImageWallpaper`のまま。適用ボタンは押していない |
| 最終version 1.7とのコード比較 | 実機確認したv1.6と最終v1.7の`classes.dex` SHA-256が一致 |
| アプリ内コードからの壁紙 setter 呼び出し | 該当なし。検索で確認 |

## 未検証事項とインストール上の制約

実機テストはAndroid 17/API 37のSony XQ-FS44で実施しました。最終version 1.7はversion 1.6と同じ`classes.dex`で、Manifest上の違いはversionCode/versionNameです。version 1.7のAPK自体はローカルdebug鍵で署名されており、元の開発者鍵で署名された元APKへの更新には使えません。ビルド鍵は`.local-signing/`に固定して、以後のGradle出力整理で変わらないようにしました。

実機の標準プレビューはアプリのプロセス停止後からの起動も含めて表示確認済みですが、「壁紙を設定」は押していません。したがって、ホーム画面へ実際に適用した後の長時間動作、画面回転、設定変更後の反映、バックグラウンド復帰、長時間メモリ挙動は未検証です。Android SDKにemulator実行ファイルとsystem imageはありませんでした。
