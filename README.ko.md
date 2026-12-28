# Hud Compass Mob Faces

[English](README.md)

HUD Compass(gigaherz) 나침반에 주변 몹의 얼굴을 표시하는 애드온입니다. Minecraft 1.21.1, NeoForge.

- 필수: HUD Compass 0.6.1
- 선택: Curios 9 이상. 서버에도 이 모드를 설치하면 `compass` 슬롯이 생기고, 그 슬롯의 나침반도 HUD를 켭니다.
- 설정: 모드 목록 > Hud Compass Mob Faces > 설정, 또는 `config/hudcompassfaces-client.toml`

## 얼굴을 만드는 방법

게임 안에서 몹의 모델과 텍스처로 아이콘을 만듭니다. 다른 모드의 몹과 GeckoLib 몹도 같은 방식입니다.

1. 몹을 게임이 실제로 그리는 방식 그대로 그리되 머리만 남깁니다. 드라운드의 겉옷이나 양털 같은 겹도 함께 나옵니다. 머리를 찾지 못하면 몸통이나 전체 모습을 쓰고, 물고기는 항상 몸 전체를 씁니다.
2. 정면에 눈이 보이면 정면, 옆에만 보이면 옆모습, 눈이 없으면 정면을 씁니다. 옆모습의 긴 목은 시작 부분만 남깁니다.
3. 흔들림이나 날갯짓 같은 동작은 모두 멈춘 기본 자세로 그리고, 살짝 숙인 얼굴은 똑바로 세웁니다. 동작이 있어야 모습이 나오는 셜커와 좀벌레만 예외입니다.
4. 도트는 섞지 않고 그대로 옮깁니다. 부위가 도트 사이에 걸치거나 기울어진 몹만 도트를 2배나 4배로 늘립니다.
5. 색이나 무늬가 다른 몹은 따로 만듭니다. 테두리의 두께와 색은 설정에서 바꿉니다.

## 직접 고치기 (리소스팩)

직접 그린 그림이 있으면 그것을 가장 먼저 씁니다.

    assets/<모드 id>/textures/hudcompassfaces/<몹 id>.png

자동 결과만 조금 바꾸려면 다음 파일을 만듭니다. 모든 항목은 생략할 수 있습니다.

    assets/<모드 id>/hudcompassfaces/<몹 id>.json

```json
{
  "parts": ["head", "jaw"],
  "view": "side",
  "rotate": { "jaw": [30, 0, 0] },
  "keep": 0.8
}
```

- `parts`: 그릴 모델 부위(GeckoLib은 본) 이름. `["*"]`은 몸 전체
- `view`: `auto`, `front`, `side`
- `rotate`: 부위별로 더 돌릴 각도(x, y, z). 입이나 뚜껑을 여는 데 씁니다. GeckoLib 몹에는 아직 적용되지 않습니다.
- `hide`: 빼고 그릴 부위 이름. 그 부위에 붙은 것도 함께 빠집니다.
- `move`: 부위별로 더 옮길 거리(x, 아래쪽 y, 뒤쪽 z). 단위는 도트이고, GeckoLib 몹에는 아직 적용되지 않습니다.
- `keep`: 위에서부터 남길 높이의 비율
- `length`: 옆모습에서 앞쪽부터 남길 길이의 비율

## 빌드

Java 21과 Gradle 8.14로 `gradle build`를 실행합니다.

## 라이선스

MIT. 로고는 Hud Compass(gigaherz)의 로고를 BSD 라이선스에 따라 바탕으로 썼습니다([고지](THIRD-PARTY-NOTICES.txt)).
