H=http://localhost:8080
U=$RANDOM$RANDOM
c() { curl -s -w ' [%{http_code}]\n' -H 'Content-Type: application/json' "$@"; }
tok() { sed 's/.*"accessToken":"\([^"]*\)".*/\1/'; }
uid() { cut -d. -f2 | tr '_-' '/+' | base64 -d 2>/dev/null | sed 's/.*"sub":"\([0-9]*\)".*/\1/'; }

c $H/health

echo "--- регистрация"
A=$(c -X POST $H/api/auth/register -d "{\"login\":\"a$U\",\"password\":\"secret123\"}" | tok)
B=$(c -X POST $H/api/auth/register -d "{\"login\":\"b$U\",\"password\":\"secret123\"}" | tok)
IA=$(echo $A | uid)
IB=$(echo $B | uid)
echo "id A=$IA, id B=$IB"

echo "--- реферальный код и регистрация по приглашению"
K=$(curl -s -H "Authorization: Bearer $A" $H/api/users/me/referral-code | sed 's/.*"referralCode":"\([^"]*\)".*/\1/')
echo "код A: $K"
c -X POST $H/api/auth/register -d "{\"login\":\"c$U\",\"password\":\"secret123\",\"referralCode\":\"$K\"}"
c -H "Authorization: Bearer $A" $H/api/users/me/referrals

echo "--- заявка A -> B"
R=$(curl -s -X POST $H/api/friend-requests -H 'Content-Type: application/json' -H "Authorization: Bearer $A" -d "{\"recipientId\":$IB}" | sed 's/.*"id":\([0-9]*\).*/\1/')
echo "id заявки: $R"
c -X POST $H/api/friend-requests -H "Authorization: Bearer $A" -d "{\"recipientId\":$IB}"
c -H "Authorization: Bearer $B" $H/api/friend-requests/incoming
c -H "Authorization: Bearer $A" $H/api/friend-requests/outgoing

echo "--- принятие и друзья"
c -X POST -H "Authorization: Bearer $A" $H/api/friend-requests/$R/accept
c -X POST -H "Authorization: Bearer $B" $H/api/friend-requests/$R/accept
c -H "Authorization: Bearer $A" $H/api/friends
c -H "Authorization: Bearer $B" $H/api/friends

echo "--- удаление из друзей (дважды) и приглашение сохраняется"
c -X DELETE -H "Authorization: Bearer $A" $H/api/friends/$IB
c -X DELETE -H "Authorization: Bearer $A" $H/api/friends/$IB
c -H "Authorization: Bearer $A" $H/api/friends
c -H "Authorization: Bearer $A" $H/api/users/me/referrals

echo "--- ошибки"
c -X POST $H/api/auth/register -d "{\"login\":\"x$U\",\"password\":\"secret123\",\"referralCode\":\"ZZZZ9999\"}"
c -X POST $H/api/auth/register -d "{\"login\":\"a$U\",\"password\":\"secret123\"}"
c $H/api/friends
c -X POST $H/api/friend-requests -H "Authorization: Bearer $A" -d "{\"recipientId\":$IA}"
c -X POST $H/api/friend-requests -H "Authorization: Bearer $A" -d '{"recipientId":9223372036854775807}'