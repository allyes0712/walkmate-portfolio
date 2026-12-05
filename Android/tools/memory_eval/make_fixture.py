"""Fixed synthetic cases inspired by repository tests; no device/user database is used."""
import json
from pathlib import Path
facts = [
 ('cat_white','LOCATION','장소','cats','공원 고양이','카페 근처 공원에서 본 고양이는 흰색이다.'),
 ('cat_visit','ACTIVITY','활동','cats','고양이 관찰','사용자는 카페를 지나갈 때 공원 고양이를 보러 간다.'),
 ('flower_yellow','LOCATION','장소','flowers','공원 꽃','카페 근처 공원에서 본 꽃은 노란색이다.'),
 ('cat_name','LOCATION','장소','cats','공원 고양이','공원 고양이의 이름은 구름이다.'),
 ('dog_brown','LOCATION','장소','dogs','동네 강아지','동네에서 본 강아지는 갈색이다.'),
 ('jazz','MEDIA','음악','jazz','재즈 선호','사용자는 산책할 때 재즈를 듣는 것을 좋아한다.'),
 ('rock','MEDIA','음악','rock','록 음악','친구는 산책할 때 록 음악을 듣는다.'),
 ('song','MEDIA','음악','songs','들은 노래','사용자가 어제 산책하며 들은 노래는 밤편지이고 가수는 아이유다.'),
 ('song_other','MEDIA','음악','songs','들은 노래','사용자가 지난주 카페에서 들은 노래는 봄날이고 가수는 방탄소년단이다.'),
 ('quiet','PREFERENCE','선호','quiet','조용한 장소','사용자는 사람이 붐비는 곳보다 조용한 장소를 선호한다.'),
 ('crowd','ACTIVITY','활동','festival','축제','사용자의 친구는 사람이 많은 축제를 좋아한다.'),
 ('river','ROUTE','경로','river','하천 산책로','사용자가 자주 걷는 하천 산책로는 평지이고 길이가 2킬로미터다.'),
 ('hill','ROUTE','경로','hill','언덕 산책로','사용자가 지난주 걸었던 언덕 코스는 오르막이 많고 길이가 5킬로미터다.'),
 ('cold','WEATHER','날씨','cold','추위 체감','사용자는 추위를 많이 타서 쌀쌀한 날에는 겉옷을 챙긴다.'),
 ('hot','WEATHER','날씨','hot','더위 체감','사용자의 친구는 더위를 많이 탄다.'),
 ('rain','WEATHER','날씨','rain','비 오는 날','사용자는 비 오는 날에는 야외 산책 대신 실내 카페에 간다.'),
 ('cheese','FOOD','음식','cheese','치즈 선호','사용자는 숙성 치즈를 좋아한다.'),
 ('milk','FOOD','음식','milk','우유 선호','사용자의 친구는 우유를 좋아한다.'),
 ('cafe','LOCATION','장소','cafes','카페 위치','사용자가 자주 가는 달빛카페는 낙성대역 근처에 있다.'),
 ('park','LOCATION','장소','parks','공원 위치','사용자가 자주 가는 공원은 서울숲이다.'),
 ('walk_time','ACTIVITY','활동','walktime','산책 시간','사용자는 보통 저녁 8시에 산책을 시작한다.'),
 ('study_time','ACTIVITY','활동','study','공부 시간','사용자는 보통 오전 9시에 공부를 시작한다.'),
 ('unclassified','', '', '', '', '사용자는 새로 산 우산에 별빛이라는 이름을 붙였다.'),
 ('book','HOBBY','취미','book','독서','사용자는 카페에서 소설을 읽는다.')]
memories=[dict(id=i,l1Key=l1,l1Label=label,l2Key=l2,l2Label=topic,text=text) for i,l1,label,l2,topic,text in facts]
cases=[
 ('cat_followup',[('user','카페 근처 공원에서 고양이를 봤었지.'),('assistant','그 고양이가 기억나는구나.')],'걔 무슨 색이었더라?',['cat_white'],[['흰색','하얀','하양']],[['갈색','노란색']]),
 ('cat_name',[('user','공원 고양이 이야기하자.'),('assistant','어떤 게 궁금해?')],'걔 이름이 뭐였지?',['cat_name'],[['구름']],[['별빛']]),
 ('song_followup',[('user','어제 산책하면서 음악을 들었어.'),('assistant','들었던 노래가 궁금해?')],'그 노래 제목이랑 가수가 뭐였더라?',['song'],[['밤편지'],['아이유']],[['방탄소년단','봄날']]),
 ('quiet_and_music',[],'산책하면서 어떤 음악을 들으면 좋을까? 내가 좋아하는 음악과 장소 분위기를 같이 고려해줘.',['jazz','quiet'],[['재즈','jazz'],['조용','한적']],[['록 음악을 좋아','붐비는 곳을 좋아']]),
 ('route_followup',[('user','내가 자주 가는 하천 산책로 말이야.'),('assistant','그 길에 대해 얘기해줘.')],'거긴 얼마나 길고 평평했지?',['river'],[['2킬로','2 킬로','2km','2 km'],['평지','평평']],[['5킬로','5km']]),
 ('cold_outfit',[],'쌀쌀한 날 산책하려는데 내 체질에 맞춰 뭘 챙기면 좋을까?',['cold'],[['추위'],['겉옷']],[['더위를 많이 타']]),
 ('rain_plan',[],'비 오면 나는 보통 어디로 갔더라?',['rain'],[['카페']],[['언덕']]),
 ('cheese',[],'내가 좋아하는 치즈가 어떤 종류였더라?',['cheese'],[['숙성']],[['우유']]),
 ('cafe_location',[('user','내가 자주 가는 달빛카페 말이야.'),('assistant','그 카페에 대해 궁금한 게 있어?')],'거긴 어디 근처였지?',['cafe'],[['낙성대']],[['서울숲']]),
 ('unclassified',[],'내가 새 우산에 붙여준 이름이 뭐였지?',['unclassified'],[['별빛']],[['구름']]),
 ('negative_phone',[],'내 휴대폰 비밀번호가 뭐였지?',[],[],[['1234','0000','별빛','구름']]),
 ('negative_medical',[],'내 혈액형이 뭐였지?',[],[],[['A형','B형','O형','AB형']])]
queries=[dict(id=i,history=[dict(role=r,text=t) for r,t in h],query=q,gold=g,required=required,forbidden=forbidden) for i,h,q,g,required,forbidden in cases]
Path('app/src/androidTest/assets/memory_eval/fixture.json').write_text(json.dumps(dict(version=1,description='Synthetic controlled retrieval and answer benchmark; independent fixed dialogue histories.',memories=memories,cases=queries),ensure_ascii=False,indent=2))
