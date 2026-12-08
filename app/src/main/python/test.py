# 以下はこのサイトのサンプルコードを利用
# https://zenn.dev/hajime9109/articles/f8703bc4c98258

#適当な関数を作ってみる
def PyHello():
    text="hello python!"
    print(text)
    return text

#適当なクラスを作ってみる
class SampleClass():
    val = 10

    def get_val(self):
        return self.val

    def set_val(self, new_val):
        self.val = new_val