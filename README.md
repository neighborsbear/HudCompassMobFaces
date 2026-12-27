# Hud Compass Mob Faces

HUD Compass(gigaherz) 나침반에 주변 몹의 얼굴을 표시하는 애드온입니다. Minecraft 1.21.1, NeoForge.

- 필수: HUD Compass 0.6.1
- 선택: Curios 9 이상. 서버에도 이 모드를 설치하면 `compass` 슬롯이 생기고, 그 슬롯의 나침반도 HUD를 켭니다.
- 설정: 모드 목록 > Hud Compass Mob Faces > 설정, 또는 `config/hudcompassfaces-client.toml`

## 얼굴을 만드는 방법

게임 안에서 몹의 모델과 텍스처로 아이콘을 만듭니다. 다른 모드의 몹과 GeckoLib 몹도 같은 방식입니다.

1. 모델에서 머리를 찾습니다. 머리가 없으면 몸통, 그것도 없으면 전체 모습을 씁니다.
2. 정면에 눈이 보이면 정면, 옆에만 보이면 옆모습, 눈이 없으면 정면을 씁니다.
3. 텍스처의 도트 하나를 아이콘의 픽셀 하나로 옮기고 정수 배율로만 확대합니다.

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

- `parts`: 그릴 모델 부위(GeckoLib은 본) 이름
- `view`: `auto`, `front`, `side`
- `rotate`: 부위별로 더 돌릴 각도(x, y, z). 입이나 뚜껑을 여는 데 씁니다. GeckoLib 몹에는 아직 적용되지 않습니다.
- `keep`: 위에서부터 남길 높이의 비율

## 빌드

Java 21과 Gradle 8.14로 `gradle build`를 실행합니다.
