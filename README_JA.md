# CloudFriends (Forge 1.20.1) — GUI試作版

Essential風の「フレンドと自分のワールドを共有する」MODの開発プロジェクトです。**まだ完成版ではありません。**

## 今回の更新
- Nキーでフレンド画面を開くキー割り当て
- 初めてワールドに入ったときに日本語チュートリアルを表示
- 「今後表示しない」を選ぶと、クライアント設定に保存
- 「今回は閉じる」なら、次回ワールド参加時に再表示
- ワールド退出後に再参加した場合も、チュートリアル表示を正しく再判定
- キー割り当ては「設定 → 操作設定 → キー割り当て → CloudFriends」から変更可能

## チュートリアルの表示内容
- CloudFriendsへようこそ！
- このMODでフレンドと一緒にマルチプレイを楽しめます。
- フレンド画面はキーボードの N キーで開きます。
- フレンド画面からワールド公開・招待コード参加ができます（Cloudflare Workerの設定が必要）。
- ワールドを開いているホストが退出すると、接続も終了します。

## 既存の試作機能
- `/cfriends add <オンラインのプレイヤー>`: 相互フレンド登録
- `/cfriends remove <オンラインのプレイヤー>`: 相互フレンド削除
- `/cfriends list`: 登録件数表示
- `/cfriends invite <オンラインのプレイヤー>`: 招待メッセージ送信（接続はまだ自動化されません）
- フレンドUUIDをワールドデータに保存

## Cloudflare中継・遠隔参加（初回実装）
- `cloudflare-relay/` にCloudflare Workers + Durable ObjectsのWebSocket中継サービスを追加
- ホストがNキー画面から「ワールドを公開」を押すと、LAN公開・部屋作成・中継接続を開始
- 招待コードは自動でクリップボードにコピー
- ゲストは同じWorker URLと招待コードを入力し、「コードで参加」を押すとローカルTCPプロキシ経由で接続
- Forge側はJava 17のWebSocket APIを使用し、追加ライブラリ不要
- ルームは3時間で期限切れ。現時点では1部屋につきゲスト1人まで
- Workers Freeで利用できるSQLite Durable Objectsを使用（無料枠・利用上限あり）
- Cloudflareへのデプロイ手順は `cloudflare-relay/README.md` を参照

**重要：通信コードは追加したけれど、Cloudflareへのデプロイと2台のPCを使った実通信テストはまだ。実際に接続できたと確認するまでは試作機能として扱ってね。**

## まだ未実装・未確認
- アカウント登録、オンライン状態、フレンド検索
- アカウント登録、オンラインのフレンド検索、フレンド一覧の常時同期
- 1部屋で2人以上のゲストを同時に接続する機能
- フレンド承認・招待の取り消し、招待リンク共有
- Cloudflare Workerをデプロイした状態での2台PC間の実通信テスト
- GitHub ActionsでForge MODのビルドとCloudflare Worker JavaScriptの構文チェックを実行

## 通信方式
ホストPCがワールドを開いている間だけ遊べる設計で、専用ゲームサーバーは借りません。ホストPCとゲストPCのMinecraft通信をCloudflare Durable ObjectsのWebSocketで中継します。Cloudflare Freeの利用上限を超えた場合は接続できなくなる可能性があります。

## ビルド
- JDK 17
- Gradle 8.8
- インターネット接続（ForgeGradle依存関係取得）

プロジェクトのフォルダで `gradle build` を実行してください。生成物は `build/libs/` に出ます。

### GitHub Actionsでビルドする場合
1. ZIPを展開して、中の `CloudFriends-Forge-1.20.1` フォルダの中身をGitHubリポジトリにアップロードします。
2. GitHubの「Actions」タブを開きます。
3. 「Build」を選び、「Run workflow」を実行します（push時にも自動実行）。
4. 成功した実行を開き、Artifactsの `cloudfriends-forge-1.20.1` をダウンロードします。
5. ZIP内のJARをForge 1.20.1の `mods` フォルダに入れます。

GitHub Actionsのビルド成功は、ゲーム内での完全な動作保証ではありません。実際の起動テストが必要です。

## 重要
このZIPはソースコードです。`mods` フォルダに入れるJARではありません。ビルド後も、Minecraftで動作確認するまでは試作版として扱ってください。
