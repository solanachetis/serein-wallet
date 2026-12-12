# Fiche Solana dApp Store — Serein 1.0.0

Tout ce qu'il faut recopier dans le portail https://publish.solanamobile.com.
Site en ligne depuis le 2026-12-09 sur Cloudflare Pages (projet `serein-wallet`). Pour le mettre à jour : `wrangler pages deploy site --project-name serein-wallet --branch main` depuis la racine du projet.

## Identité

| Champ | Valeur |
|---|---|
| Nom de l'app (≤ 25) | Serein |
| Nom du paquet Android | `app.serein.wallet` (ne pourra jamais changer) |
| Version | 1.0.0 (versionCode 1) |
| Android minimum | 12 (API 31) |
| Langue | Français |
| Catégorie | Finance |
| Âge | Adultes (18+) : l'app manipule des cryptomonnaies |

## Liens et contacts

| Champ | Valeur |
|---|---|
| Site de l'app | https://serein-wallet.pages.dev |
| Politique de confidentialité | https://serein-wallet.pages.dev/confidentialite |
| Conditions d'utilisation | https://serein-wallet.pages.dev/conditions |
| Email de support | solanachetis@gmail.com |
| Email de contact | solanachetis@gmail.com |

## Description courte (47 caractères sur 50)

Le wallet Solana qui vérifie avant chaque envoi

## Description longue

Serein est un wallet Solana pensé pour le Seeker. Il relie le wallet de ton téléphone et vérifie chaque envoi avant que tu signes. Tes clés et ta phrase secrète restent dans le Seed Vault : Serein ne les voit jamais.

CINQ CONTRÔLES AVANT TA SIGNATURE
• L'envoi testé sur le réseau : Serein fait tourner l'envoi sur Solana sans rien envoyer et te montre ce qui quittera vraiment ton wallet, frais compris. Si plus d'argent partirait que prévu, il bloque.
• L'adresse confirmée : tu touches le début et la fin de l'adresse que le destinataire t'a donnés. Une adresse piégée qui ressemble à la bonne ne passe pas.
• Les jetons d'arnaque écartés : les jetons d'arnaque connus et ceux sans prix fiable ne comptent pas dans ton solde.
• Une limite par jour : tu choisis combien peut partir chaque jour.
• Les autorisations en vue : Serein liste les applis qui peuvent dépenser tes jetons et te laisse leur retirer ce droit.

AU QUOTIDIEN
• Envoyer et recevoir du SOL et des jetons, avec QR code.
• Échanger entre SOL, USDC et d'autres jetons connus, vérifié avant de signer.
• Ton historique en phrases simples : « Envoyé 0,5 SOL à Marc ».
• Des alertes quand un prix dépasse ou descend sous ton seuil.
• Un widget avec ton solde, que tu peux masquer.
• Verrouillage par empreinte ou code.

CE QUE SEREIN NE FAIT JAMAIS
Pas de compte, pas d'email, pas de publicité, pas de statistiques d'usage. Serein ne garde aucune de tes données sur un serveur, et ne signe jamais à ta place : chaque envoi attend ta validation dans ton wallet.

Serein est une app indépendante. Les prix viennent de CoinGecko et les échanges passent par Jupiter. Rien dans Serein n'est un conseil financier.

## Nouveautés de la version 1.0.0

Première version de Serein : envoyer, recevoir et échanger avec une vérification sur le réseau avant chaque signature, jetons d'arnaque écartés, limite d'envoi par jour, alertes de prix et widget.

## Visuels (dossier `store/visuels`)

| Fichier | Taille | Rôle |
|---|---|---|
| `icone-512.png` | 512 × 512, fond plein, sans transparence | Icône |
| `banniere-1200x600.png` | 1200 × 600 | Bannière |
| `captures/01.png` à `07.png` | 1080 × 1920 (9:16), toutes identiques | Captures, dans cet ordre |

Ordre des captures : 01 Accueil, 02 Vérifié avant chaque envoi, 03 La bonne adresse, 04 Les arnaques mises à part, 05 Historique en clair, 06 Alertes, 07 Sécurité.

Les captures viennent d'une version de démonstration (`-Pserein.demo=true`, voir `app/src/main/java/app/serein/wallet/demo/Demo.kt`) : solde, contacts et adresses inventés, aucune vraie donnée. Pour les refaire : `.\store\make-visuals.ps1` (les textes sont dans `store/src/visuals.html`).

Contrôle « zéro position » fait le 2026-12-09 sur toutes les images du site et du store : métadonnées, lecture du texte et contrôle à l'œil, rien de privé.

## Notes pour le relecteur (champ « notes » du portail, si demandé)

Serein ne crée ni n'importe de clé : il se connecte au wallet du Seeker (Seed Vault) par Mobile Wallet Adapter. Pour tester sans dépenser, ouvre Envoyer, choisis une adresse et un petit montant, puis va jusqu'à « Vérifier l'envoi » : la vérification sur le réseau se fait sans rien envoyer. Rien ne part tant que la signature n'est pas faite dans le wallet.
