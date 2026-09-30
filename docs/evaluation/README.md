# RAG Evaluation

고정된 질문 세트로 HSU Guide의 조건 해석, 검색, 답변 생성을 측정한다. 계약은 [SPEC.md 9장](../SPEC.md#9-evaluation-계약)을 따른다.

## 실행

로컬 PostgreSQL(`docker compose up -d`)에 문서가 등록되어 있어야 한다. `OPENAI_API_KEY` 등은 셸 환경변수나 저장소 루트의 `.env`에서 읽는다.

```powershell
Set-Location backend
$env:GRADLE_USER_HOME = Join-Path (Resolve-Path ..) '.gradle-local'

# 조건 해석 + 질문 embedding + pgvector 검색만 측정 (LLM 호출 없음)
.\gradlew.bat ragEvaluation

# 검색 지표 + ChatService 전체 흐름(LLM 포함)
.\gradlew.bat ragEvaluation -Pmode=full
```

| 옵션 | 기본값 | 설명 |
|---|---|---|
| `-Pmode` | `retrieval` | `retrieval` 또는 `full` |
| `-Pdataset` | 번들된 `hsu-rag-eval.yaml` | 다른 데이터셋 파일 경로 |
| `-Poutput` | `../docs/evaluation/results` | 보고서 출력 폴더 |

결과는 `results/<실행시각>-<mode>.json`(전체 원자료)과 `.md`(사람이 읽는 요약)로 저장된다. 두 파일에는 커밋 해시, 데이터셋 sha256, 모델, embedding 차원, Top-K, 최소 점수, chunking 설정과 등록 문서 목록이 함께 기록된다.

`full` 모드는 문항마다 chat model을 한 번 호출한다(33문항 기준 약 3~4분). 생성 결과는 실행마다 달라질 수 있으므로 모델이나 prompt를 비교할 때는 같은 데이터셋으로 여러 번 실행해 비교한다.

## 데이터셋

[`backend/src/evaluation/resources/hsu-rag-eval.yaml`](../../backend/src/evaluation/resources/hsu-rag-eval.yaml). 정답 페이지는 PDF 원문을 사람이 확인해 지정했다.

```yaml
- id: grad-korean-literature-2025
  category: VERSION_CONFLICT          # SIMPLE_FACT, MULTI_DOCUMENT, FILTER, VERSION_CONFLICT, CLARIFICATION,
                                      # NO_ANSWER, EXACT_TERM, ABBREVIATION, PROMPT_INJECTION
  question: "2025학번 한국어문학 졸업요건에서 단일전공 전공학점은 몇 학점이야?"
  filters: {}                         # 선택: API 요청의 명시 filters
  expectedCriteria:                   # 선택: 조건 해석 기대값. 적지 않은 필드는 "비어 있어야 함"
    department: "한국어문학"
    admissionYear: 2025
    documentTypes: [GRADUATION_REQUIREMENTS]
  expectedStatus: ANSWERED            # ANSWERED | INSUFFICIENT_EVIDENCE | NEEDS_CLARIFICATION | FILTER_CONFLICT
  alsoAcceptable: []                  # 함께 정답으로 인정할 상태
  expectedSources:                    # 문서 제목 + 1-based 페이지
    - { document: "계열·전공별 최소 전공 이수학점 현황(2023~2025학번)", pages: [3] }
  expectedKeywords: ["48"]            # ANSWERED 답변에 모두 포함되어야 함(공백 무시)
  forbiddenPhrases: []                # 답변에 나오면 안 되는 문구
  tags: [known-gap-...]               # 현재 코드가 아직 만족하지 못하는 목표 동작
```

- 같은 `group`을 가진 출처는 같은 근거의 대체 위치다. 예를 들어 휴학 6학기 제한은 `휴학 안내` p1과 가이드북 p40 중 하나만 찾으면 된다.
- 문서 제목은 [`document-metadata.yaml`](../document-metadata.yaml)의 `title`과 같아야 한다. 단위 테스트와 러너 시작 시점에 모두 검사한다.
- `known-gap-*` 문항은 지금 실패하는 것이 정상이다. 목표 동작을 먼저 고정해 두고, 개선 후 통과하는지 확인하는 용도다.

## 지표 정의

| 지표 | 정의 |
|---|---|
| Hit@1 / Hit@K | 정답 chunk가 1위 / Top-K 안에 있는 문항 비율. 정답 chunk는 문서 제목이 같고 페이지 범위가 기대 페이지와 겹치는 chunk다. |
| MRR | 첫 정답 chunk 순위의 역수 평균(없으면 0) |
| Recall@K | 근거 그룹 중 Top-K가 하나 이상 찾은 그룹의 비율, 문항 평균. SPEC 9.5 게이트에 사용한다. |
| 판독 불가 chunk 비율 | Top-K chunk 중 공백을 뺀 글자에서 한글 음절 비율이 10% 미만인 chunk의 비율 |
| 조건 해석 정확도 | `expectedCriteria`가 있는 문항에서 학과·입학년도·학년도·문서유형이 모두 일치한 비율. `FILTER_CONFLICT` 문항은 충돌 예외가 발생했는지로 판정한다. |
| 추가 질문 성공률 | `NEEDS_CLARIFICATION` 문항이 실제로 추가 질문을 반환한 비율(retrieval 모드는 결정 규칙으로 예측) |
| 상태 정확도 | 실제 상태가 `expectedStatus` 또는 `alsoAcceptable`에 속한 비율 |
| 핵심어 충족률 | `ANSWERED`가 기대되고 핵심어가 있는 문항에서 모든 핵심어가 답변에 포함된 비율. 허용된 거부는 제외한다. |
| 인용 유효성 | 반환된 출처 중 실제 READY chunk의 (문서, 페이지 범위)와 일치하는 비율 |
| 출처 정확도 | 답변 문항별로 반환 출처 중 기대 출처에 해당하는 비율의 평균 |
| 거부 성공률 / 잘못된 거부율 | 근거 없음 문항의 `INSUFFICIENT_EVIDENCE` 비율 / 답해야 하는 문항이 거부된 비율 |
| 점수 분포 | 첫 정답 chunk의 cosine similarity와 근거 없음 문항의 최고 점수. 관련도 임계값을 정할 때 쓴다. |

핵심어 충족은 숫자가 **어느 열의 값인지**까지는 판정하지 못한다. 표 문항은 `.md` 상세의 답변과 출처를 사람이 함께 확인한다(SPEC 9.3 source support 수동 판정).

## 결과 요약

| 지표 | 기준선 (수정 전) | 수정 후 |
|---|---|---|
| Hit@1 | 0.630 | **0.852** |
| Hit@5 / Recall@5 | 0.852 | **1.000** |
| MRR | 0.735 | **0.920** |
| 판독 불가 chunk 비율 (Top-5) | 0.052 | **0.000** |
| 조건 해석 정확도 | 0.967 | 0.970 |
| 추가 질문 / 필터 충돌 감지 | 1.000 / 1.000 | 1.000 / 1.000 |
| 상태 정확도 | 0.788 | **0.970** (재실행 0.939) |
| 핵심어 충족률 | 0.783 | **0.957** |
| 인용 유효성 / 존재하지 않는 출처 | 1.000 / 0건 | 1.000 / 0건 |
| 출처 정확도 | 0.896 | 0.924 |
| 근거 없음 거부 성공률 | 1.000 | 1.000 |
| 답해야 하는 질문의 잘못된 거부율 | 0.231 | **0.000** (재실행 0.038) |
| 졸업요건 5문항: 정답 숫자 + 정답 학번 페이지 | 0/5 | **5/5** (재실행 5/5) |
| 지연 시간 p50 / p95 | chat 4.7 / 18.5s | chat 4.9 / 13.2s, embedding 154 / 662ms, search 28 / 59ms |

- 기준선: [retrieval](results/20260930-210939-retrieval.md), [full](results/20260930-211529-full.md). 커밋 `b58b2df`, `heading-paragraph-v1`, chunk 750개.
- 수정 후: [full](results/20260930-214436-full.md). `heading-paragraph-v2`, chunk 623개.
- 공통 설정: `gpt-5-mini`, `text-embedding-3-small`(1536), Top-K 5, 최소 점수 0.0.

SPEC 9.5 품질 게이트 4개는 수정 전후 모두 통과했다. 수정 전에는 게이트를 통과하면서도 졸업요건 답변이 모두 틀렸다. 게이트만으로는 답변 품질을 판단할 수 없어서, 표 문항은 답변과 출처를 사람이 함께 확인한다.

남은 실패는 `abbreviation-cs-21`(known-gap)이다. 재실행에서는 `double-major-eligibility`가 한 번 거부됐다. 검색은 정답(p38 신청 자격)을 1위로 찾았지만, "언제부터"가 신청 기간과 신청 자격 중 무엇을 묻는지 모호해 생성 단계에서 답이 갈린 것으로 보인다.

## 수정한 문제

### 1. 가이드북 32쪽에서 이전 쪽 텍스트가 중복 추출됨

`2026 신·편입생 대학생활 가이드북`은 펼침면 구조라 32/112쪽이 옆 페이지의 글자를 페이지 밖(x < 0)에 함께 담고 있다. PDFBox `PDFTextStripper`가 이 글자까지 추출해 **N쪽 내용이 N+1쪽 번호로 한 번 더 저장됐다**(중복 chunk 94개). 출처 페이지가 어긋날 수 있었고, 같은 내용이 Top-5 두 자리를 차지했다.

수정: `PdfBoxTextExtractor`가 CropBox 밖에 중심이 있는 글자를 버린다. 가이드북 chunk는 444개에서 319개로 줄었고, 남은 중복 1건은 원문 한 페이지에 같은 일정 문구가 두 번 나오는 경우다.

### 2. 문서 유형 키워드가 정답 문서를 걸러냄

"규정"은 `REGULATION`, "복수전공"·"다전공"은 `MAJOR_GUIDE` 강제 필터로 바뀌었다. 그런데 `REGULATION` 문서는 없고, `MAJOR_GUIDE` 문서는 텍스트가 깨져 있어 답할 수 있는 질문 3개가 거부됐다.

수정: 질문 키워드로 거는 문서 유형 필터는 졸업요건만 남겼다. 명시적 `filters.documentTypes`는 그대로 필터로 쓴다. 장학금 문항은 가이드북 p60도 같은 내용을 담고 있어 대체 정답으로 추가했다.

### 3. 졸업학점 표에서 다른 학번 표로 답함

수정 전에는 `full` 모드 세 번의 실행에서 졸업요건 5문항 중 정답 숫자를 정답 학번 페이지만 인용해 답한 경우가 한 번도 없었다. 원인은 셋이었다.

- **잘못된 heading.** 목록 기호 패턴 `[가-힣][.)]`이 "함.  ※자격증관"을 heading으로 잡아 2023~2025 문서의 모든 chunk 앞에 붙였다.
- **표 제목이 chunk 중간에 묻힘.** `(별표 1-21) … (2021학번부터 적용)`이 heading으로 인식되지 않아 chunk가 페이지를 넘나들며 두 학번의 표를 섞었다.
- **입학년도 필터가 문서 단위.** 한 PDF에 학번별 표가 페이지마다 있어 필터로 페이지를 가를 수 없었고, 벡터 유사도도 학번을 구분하지 못했다.

수정:
- 목록 기호는 가나다 순서 기호만 인정한다.
- 별표 제목을 heading으로 인식해 표마다 chunk를 나누고, 모든 chunk 앞에 학번이 들어간 제목을 붙인다.
- heading의 `N학번부터 적용`으로 chunk 단위 적용 학번을 저장하고(예: 2019~2022 문서 p3 → 2021~2021), 검색 시 chunk 단위로도 입학년도를 거른다.
- 2023~2025 표 헤더에 병합 셀 설명(숫자가 6개인 행은 계열공통학점이 생략된 것)을 추가했다.

chunking 규칙이 바뀌어 알고리즘 버전을 `heading-paragraph-v2`로 올리고 9개 문서를 모두 재색인했다. 재색인 전 DB는 `tmp/db-backups/`에 백업했다.

## 남은 문제

### 다전공 길잡이 PDF 전체가 판독 불가 — 중간

`2025 전공소개 책자 - 다전공 길잡이`는 글꼴에 유니코드 매핑이 없어 chunk 233개의 한글 비율이 0.1%다. 평가 이후 PDF와 manifest에서 이 문서를 제외했다. 다만 같은 유형의 PDF가 다시 들어오면 여전히 `READY`로 등록된다.

개선 후보: 등록 시 한글 비율 등으로 판독성을 검사해 `FAILED`(422)로 처리한다. OCR은 MVP 범위 밖이다.

### 줄임말 미해석 — 중간 (계획된 4단계)

"21학번 컴공"은 학과와 입학년도를 모두 인식하지 못해 추가 질문으로 빠진다(`abbreviation-cs-21`).

### 표 헤더 선택이 학번 범위에 하드코딩됨 — 낮음

`JdbcVectorSearchStore`는 문서의 입학년도 범위(2019~2022, 2023~2025)로 표 열 설명을 고른다. 2026학번 이후 졸업학점 문서를 추가하면 설명이 붙지 않는다. 설명을 문서 metadata로 옮기는 방안을 검토한다.

### 관련도 임계값 — 정보

첫 정답 chunk 점수의 최솟값(0.391)이 근거 없음 문항의 최고 점수(0.424)보다 낮아, 임계값으로 둘을 나눌 수 없다. 근거 없음 3문항은 모두 LLM 단계에서 올바르게 거부됐으므로 `HSU_RETRIEVAL_MIN_SCORE=0.0`을 유지한다.

## 알려진 한계

- Token 사용량은 아직 수집하지 않는다(PLAN Phase 10).
- 생성 결과는 실행마다 달라진다. 수정 후 결과는 두 번 실행해 확인했다.
- 문항 33개는 SPEC의 시작 규모(20~30개)를 조금 넘는다. 유형별 문항 수가 적어 문항 하나에 비율이 크게 움직인다.
