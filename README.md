# 「らじすな」 for Android

「らじすな（Radio Snap）」は、インターネットラジオの番組データをダウンロードして再生するアプリです。  
取得できるのは、過去1週間分の、現在位置で聴取可能なradikoの配信データです。  
未来の番組データは予約データとして登録できます。

### ■ 最終動作確認環境

Android Studio: Otter | 2025.2.1 Patch 1  
Gradle: 7.4+  
minSdk: 30  
targetSdk: 35

### ■ 前準備

このアプリは、サーバのAPIと連携して稼働します。  
アプリを動かすには、自前のサーバに必要なAPIやデータを配置する必要があります。  
サーバに必要なAPIは、[こちらから取得](https://github.com/jjworkshop/RadikoAPI/tree/master)して下さい。

### ■ ffmpegについて

番組のダウンロードは ffmpeg を利用しています。  
2025/11時点で稼働するバージョンを利用していますが、必要な情報は[こちらから取得](https://github.com/arthenica/ffmpeg-kit)して下さい。  
このアプリで利用しているバージョンは[ffmpeg-kit-full v6.1.4](https://central.sonatype.com/artifact/com.mrljdx/ffmpeg-kit-full)です。  

### ■ ソースコードの修正

前準備にて設定したAPIのパスをソースコードで指定します。  

**App.kt**  
以下の２行をAPIのあるサーバーに合わせて値を変更して下さい。

<pre>
private const val JJW_DOMAIN = "https://hogehoge.com"
const val API_PATH = "$JJW_DOMAIN/AppRadioSnap/API/"
</pre>

### ■ 既知の問題

アプリがバックグラウンドで番組再生を停止している場合、他の音声再生後に終了すると自動に本アプリの音声を再生する場合があります。修正はそれほど難しくないと思いますが未修正です。  
再生中に他のアプリの音声が開始したら自動停止し、そちらのアプリが停止したら再開するようにプログラムしているのですが、再生中だったのかどうかの判定を入れてないためこの現象がでているのだと思います。





