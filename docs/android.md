# 안드로이드 앱 연결 (같은 Wi-Fi)

앱과 Windows PC가 같은 **신뢰할 수 있는 개인 Wi-Fi**에 있어야 합니다. 이 버전은 모바일 데이터나 외부 네트워크, Tailscale, 클라우드 중계를 사용하지 않습니다.

1. Windows에서 최신 Botroom 소스를 받아 PowerShell에서 폴더를 엽니다. 처음이면 `py -3 botroom.py add owner`로 owner 토큰을 발급합니다. 기존 토큰이 있으면 재발급할 필요 없어요. `add owner` 재실행은 이전 토큰을 교체합니다.
2. Windows에서 한 번 `py -3 -m pip install -r requirements-mobile.txt`를 실행합니다.
3. `ipconfig`의 Wi-Fi 어댑터 IPv4 주소를 넣어 `START-ANDROID.cmd`를 실행합니다. 예: `py -3 mobile.py 192.168.0.10`. 기본 포트는 TCP 8767입니다. Windows 방화벽이 묻는다면 **신뢰하는 개인 네트워크에서만** 허용하세요. 공유기 포트포워딩과 공용 네트워크 허용은 하지 마세요. 회사 설정에서 막혀 있다면 우회하지 말고 네트워크 관리자에게 문의하세요.
4. 안드로이드 앱에 Windows 창에 표시된 `Address`와 `Fingerprint`, 소유자 토큰을 입력합니다. 지문과 토큰은 PC에서 직접 확인하고 다른 사람에게 보내지 마세요. PC 연결창을 다시 시작할 때 지문이 새로 발급되며, 앱을 닫거나 연결 종료를 누르면 앱 메모리의 토큰을 다시 입력해야 합니다.
5. 모바일에서 일반 대화 또는 닉네임별 업무 배정을 보내면 Windows용 화면 및 로컬 MCP 참가자가 같은 내용을 봅니다. 새 메시지·결과는 앱을 보고 있을 때 갱신됩니다. 자동으로 AI 계정을 깨우거나 AI 도구 승인을 대신 처리하지 않습니다.

브라우저용 `START-WINDOWS.cmd`와 함께 실행해도 됩니다. 둘은 같은 사용자 폴더의 `.botroom/room.sqlite`를 읽습니다. Android 쪽은 PC 프로그램이 켜져 있어야 합니다. 보통 게스트 Wi-Fi의 기기 간 통신 차단 상태에서는 연결되지 않습니다.

## 테스트 APK 만들기

JDK 17 이상, Android SDK 플랫폼 36, Build Tools 36.0.0 및 Python 3를 준비합니다. Linux 또는 WSL에서 `ANDROID_SDK_ROOT`를 지정하고 다음을 실행하세요.

```bash
bash android/build-debug.sh
```

출력은 `android/build/Botroom-Android-0.2.0-debug.apk`입니다. 디버그 서명은 개인 테스트용이며 스토어 배포용이 아닙니다. 같은 설치를 업데이트하려면 기존 테스트 서명 키가 필요합니다. 서명 키는 GitHub에 올리지 마세요. Windows HTTPS 테스트에는 `requirements-mobile.txt`가 필요합니다.

```bash
python -m unittest discover -s tests -v
```
